#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <algorithm>
#include <vector>

namespace voxmorph {

/**
 * Lock-free Single-Producer Single-Consumer (SPSC) Ring Buffer.
 * Capacity is rounded up to a power of two so wrap-around uses a cheap bitmask.
 * Safe for real-time audio callbacks (zero allocations, wait-free, acquire/release ordering).
 */
template <typename T>
class LockFreeRingBuffer {
public:
    explicit LockFreeRingBuffer(size_t requestedCapacity)
        : capacity_(nextPowerOfTwo(std::max<size_t>(requestedCapacity, 64))),
          mask_(capacity_ - 1),
          buffer_(capacity_, T{}) {}

    size_t capacity() const noexcept { return capacity_; }

    void reset() noexcept {
        readIndex_.store(0, std::memory_order_relaxed);
        writeIndex_.store(0, std::memory_order_relaxed);
    }

    size_t availableRead() const noexcept {
        const size_t w = writeIndex_.load(std::memory_order_acquire);
        const size_t r = readIndex_.load(std::memory_order_relaxed);
        return w - r;
    }

    size_t availableWrite() const noexcept {
        const size_t w = writeIndex_.load(std::memory_order_relaxed);
        const size_t r = readIndex_.load(std::memory_order_acquire);
        return capacity_ - (w - r);
    }

    /**
     * Pushes up to `count` elements into the ring buffer.
     * Returns the number of elements actually written.
     */
    size_t push(const T* data, size_t count) noexcept {
        const size_t w = writeIndex_.load(std::memory_order_relaxed);
        const size_t r = readIndex_.load(std::memory_order_acquire);
        const size_t freeSpace = capacity_ - (w - r);
        const size_t toWrite = std::min(count, freeSpace);

        if (toWrite == 0) return 0;

        const size_t startIdx = w & mask_;
        const size_t firstPart = std::min(toWrite, capacity_ - startIdx);
        const size_t secondPart = toWrite - firstPart;

        std::memcpy(&buffer_[startIdx], data, firstPart * sizeof(T));
        if (secondPart > 0) {
            std::memcpy(&buffer_[0], data + firstPart, secondPart * sizeof(T));
        }

        writeIndex_.store(w + toWrite, std::memory_order_release);
        return toWrite;
    }

    /**
     * Pops up to `count` elements from the ring buffer.
     * Returns the number of elements actually read.
     */
    size_t pop(T* dest, size_t count) noexcept {
        const size_t r = readIndex_.load(std::memory_order_relaxed);
        const size_t w = writeIndex_.load(std::memory_order_acquire);
        const size_t available = w - r;
        const size_t toRead = std::min(count, available);

        if (toRead == 0) return 0;

        const size_t startIdx = r & mask_;
        const size_t firstPart = std::min(toRead, capacity_ - startIdx);
        const size_t secondPart = toRead - firstPart;

        std::memcpy(dest, &buffer_[startIdx], firstPart * sizeof(T));
        if (secondPart > 0) {
            std::memcpy(dest + firstPart, &buffer_[0], secondPart * sizeof(T));
        }

        readIndex_.store(r + toRead, std::memory_order_release);
        return toRead;
    }

    /**
     * Discards up to `count` oldest elements (useful for keeping latency bounded).
     */
    size_t skip(size_t count) noexcept {
        const size_t r = readIndex_.load(std::memory_order_relaxed);
        const size_t w = writeIndex_.load(std::memory_order_acquire);
        const size_t available = w - r;
        const size_t toSkip = std::min(count, available);
        readIndex_.store(r + toSkip, std::memory_order_release);
        return toSkip;
    }

private:
    static size_t nextPowerOfTwo(size_t v) noexcept {
        size_t p = 1;
        while (p < v) p <<= 1;
        return p;
    }

    const size_t capacity_;
    const size_t mask_;
    std::vector<T> buffer_;

    // Separate cache lines to prevent false sharing between audio & AI threads.
    alignas(64) std::atomic<size_t> writeIndex_{0};
    alignas(64) std::atomic<size_t> readIndex_{0};
};

}  // namespace voxmorph
