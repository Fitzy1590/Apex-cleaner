package com.fitzy.apexcleaner.core;

/** Runs inside the Shizuku helper. Only touches other apps' cache folders. */
interface IShellFiles {
    void destroy() = 16777114;

    /** Package names that have a cache folder on shared storage. */
    String[] cachePackages() = 1;

    /** "size<TAB>path" lines for files inside one app's cache folder (capped). */
    String[] cacheFiles(String pkg) = 2;

    /** Deletes files; the helper refuses anything that is not inside Android/data/<app>/cache. */
    boolean[] deleteCacheFiles(in String[] paths) = 3;

    /** Reads one of the three window-animation speeds; empty if the helper refuses the key. */
    String getAnimScale(String key) = 4;

    /** Sets one of the three window-animation speeds. Refuses every other setting. */
    boolean setAnimScale(String key, String value) = 5;

    /** Android's camera / microphone privacy switch: 1 = blocked, 0 = allowed, -1 = unknown or refused. */
    int getSensorBlocked(String sensor) = 6;

    /** Blocks or allows "camera" or "microphone" only. Returns true if the phone accepted it. */
    boolean setSensorBlocked(String sensor, boolean blocked) = 7;

    /** Android's activity level for one app: 10 active, 20 working set, 30 frequent, 40 rare, -1 unknown or refused. */
    int getStandbyBucket(String pkg) = 8;

    /** Sets "active", "working_set", "frequent" or "rare" only. Never closes the app. Refuses clock, system and push apps. */
    boolean setStandbyBucket(String pkg, String bucket) = 9;

    /** "kb<TAB>process" lines from the phone's memory report, biggest first (read only). */
    String[] memoryByProcess() = 10;

    /** Last text a helper command printed (for plain-words failure reasons). */
    String lastOutput() = 11;

    /** Android's own "Force stop" for one app. Refuses clock, system, push and helper apps. */
    boolean forceStop(String pkg) = 12;

    /** Blocks (true) or restores (false) an app's permission to run or auto-start in the background. Refuses the same apps. */
    boolean setBackgroundBlocked(String pkg, boolean blocked) = 13;

    /** 1 = background run blocked, 0 = allowed, -1 = unknown. */
    int getBackgroundBlocked(String pkg) = 14;

    /** Asks one app to give back spare memory. Never closes it. Refuses clock, system, push and helper apps. */
    boolean trimMemory(String pkg) = 15;

    /** "wakeups<TAB>package" lines from the phone's alarm report (read only). */
    String[] wakeups() = 16;

    /** Turns a preinstalled system app off (true) or back on (false) with Android's own pm command. Only the Debloater safe list can be turned off. */
    boolean setPackageEnabled(String pkg, boolean enabled) = 17;
}
