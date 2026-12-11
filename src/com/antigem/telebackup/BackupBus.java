package com.antigem.telebackup;

import java.util.LinkedList;

/** Shared state between the upload service and the UI (both run in the same process). */
public class BackupBus {
    public static class S {
        public volatile boolean running = false;
        public volatile boolean stop = false;
        public volatile boolean finished = false;
        public volatile boolean preview = false;

        public volatile long total = 0;
        public volatile long sent = 0;
        public volatile long failed = 0;
        public volatile long skipped = 0;
        public volatile long oversize = 0;
        public volatile long split = 0;
        public volatile long bytesTotal = 0;
        public volatile long bytesDone = 0;

        public volatile String phase = "";
        public volatile String current = "";
        public volatile long startedAt = 0;
        public volatile long finishedAt = 0;

        private final LinkedList<String> log = new LinkedList<>();

        public synchronized void reset() {
            running = true;
            stop = false;
            finished = false;
            total = sent = failed = skipped = oversize = split = 0;
            bytesTotal = bytesDone = 0;
            phase = "";
            current = "";
            startedAt = System.currentTimeMillis();
            finishedAt = 0;
            log.clear();
        }

        public synchronized void addLog(String s) {
            log.add(s);
            while (log.size() > 250) log.removeFirst();
        }

        public synchronized String logText() {
            StringBuilder b = new StringBuilder();
            for (String s : log) b.append(s).append('\n');
            return b.toString();
        }
    }

    public static final S state = new S();
}
