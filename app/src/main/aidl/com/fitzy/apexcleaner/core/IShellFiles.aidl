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
}
