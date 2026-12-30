package com.voxmorph.ai.shizuku;

/**
 * AIDL interface exposed by ShizukuAudioUserService running inside the Shizuku
 * privileged process (ADB shell UID 2000).
 */
interface IShizukuAudioService {

    /** Returns the UID and SELinux context of the running service process. */
    String getProcessIdentity() = 1;

    /**
     * Checks whether the given package holds privileged audio permissions and
     * inspects AppOps state for microphone & concurrent capture.
     */
    String inspectAudioCapabilities(String targetPackage) = 2;

    /**
     * Attempts to configure AppOps and privileged audio routing allowances for
     * the voice converter app and PUBG Mobile via shell/hidden APIs.
     * Returns a structured multi-line diagnostic report.
     */
    String configurePrivilegedAudio(String voiceAppPackage, String gamePackage) = 3;

    /**
     * Runs read-only audio policy diagnostics (`dumpsys audio`, active input
     * devices, SCO status, and `tinymix` availability) to report exact hardware
     * routing state on Snapdragon 8 Gen 1 / Motorola MyUX.
     */
    String queryAudioRoutingStatus() = 4;

    /**
     * Attempts to toggle speakerphone / Bluetooth SCO / communication device
     * via AudioManager / cmd audio inside the privileged shell context.
     */
    String setCommunicationRoute(int routeMode) = 5;

    /**
     * Executes a safe allow-listed audio inspection command (`appops`, `dumpsys audio`,
     * `cmd audio`, `tinymix` read). Arbitrary shell execution is rejected.
     */
    String executeSafeAudioCommand(String commandKey) = 6;

    /** Required by Shizuku UserService specification for clean teardown. */
    void destroy() = 16777114;
}
