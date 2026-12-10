// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class RootFreezeGuardTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void guardScriptUsesBuiltinReadWithoutForksAndFifteenSecondPoll() {
        assertEquals(15L, RootFreezeGuard.POLL_SECONDS);
        String script = RootFreezeGuard.guardScript(10299, "/data/no_backup");
        assertTrue(script.contains("GUARD_UID=10299;"));
        assertTrue(script.contains("GUARD_FLAG='/data/no_backup/guard.enable'"));
        assertTrue(script.contains("GUARD_LOCK='/data/no_backup/guard.lock'"));
        assertTrue(script.contains("GUARD_LOG='/data/no_backup/guard.log'"));
        assertTrue(script.contains("GUARD_STATE='/data/no_backup/band-state.json'"));
        assertTrue(script.contains("*'\"registered\":true'*"));
        assertTrue(script.contains("IFS= read -r v"));
        assertTrue(script.contains("if [ \"$v\" = 1 ];"));
        assertTrue(script.contains("sleep 15;"));
        assertFalse("Must not fork cat", script.contains("cat "));
        assertFalse("Must not fork subshells", script.contains("$("));
        assertFalse("Must not fork basename", script.contains("basename"));
        assertFalse("Must not fork dirname", script.contains("dirname"));
    }

    /**
     * {@code pidof} matches /proc/<pid>/comm, which the kernel truncates to 15 characters. This
     * package name is longer, so pidof would report a running app as absent.
     */
    @Test public void guardScriptNeverUsesPidofForLiveness() {
        String script = RootFreezeGuard.guardScript(10299, "/data/no_backup");
        assertFalse(script.contains("pidof"));
        assertTrue("Liveness comes from the cgroup pid glob", script.contains("pid_*/cgroup.freeze"));
    }

    @Test public void guardScriptWritesOnlyToItsOwnLog() {
        String script = RootFreezeGuard.guardScript(10299, "/data/no_backup");
        // Every diagnostic goes to the file; nothing may target the stdout of a dead parent.
        assertFalse(script.contains("echo thaw \"${p##*/}\";"));
        assertTrue(script.contains(">> \"$GUARD_LOG\""));
        assertTrue(script.contains("am start-foreground-service --user 0 -n "
                + "io.github.zhushao233.mibandoplusbridge.fly/"
                + "io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService"));
    }

    @Test public void guardScriptBacksOffWithoutSubshells() {
        String script = RootFreezeGuard.guardScript(10299, "/data/no_backup");
        for (int seconds : RootFreezeGuard.BACKOFF_SECONDS) {
            assertTrue("Missing backoff " + seconds, script.contains("sleep " + seconds + ";;"));
        }
        assertTrue(script.contains("case $GUARD_FAIL in"));
    }

    @Test public void guardLoopThawsFrozenFilesAndLeavesUnfrozenAlone() throws Exception {
        Assume.assumeTrue("requires a POSIX shell", new File("/bin/sh").canExecute());
        File noBackup = folder.newFolder("no_backup");
        File log = new File(noBackup, RootFreezeGuard.LOG_FILE);
        File root = folder.newFolder("uid_10299");
        File unfrozen = new File(root, "pid_100/cgroup.freeze");
        File frozenNewline = new File(root, "pid_200/cgroup.freeze");
        File frozenNoNewline = new File(root, "pid_300/cgroup.freeze");
        File empty = new File(root, "pid_400/cgroup.freeze");
        for (File file : new File[] {unfrozen, frozenNewline, frozenNoNewline, empty}) {
            assertTrue(file.getParentFile().mkdirs());
        }
        write(unfrozen, "0\n");
        write(frozenNewline, "1\n");
        write(frozenNoNewline, "1");
        write(empty, "");

        String script = RootFreezeGuard.guardScript(10299, noBackup.getAbsolutePath());
        // The polling pass only: from the glob expander up to the branch that would start the app,
        // so this test never shells out to `am`. The slice still needs the header variables, which
        // is why they are prepended instead of run.
        int passStart = script.indexOf("set -- ");
        int passEnd = script.indexOf("if [ \"$GUARD_ALIVE\" = 0 ]");
        assertTrue("Polling pass must be locatable", passStart >= 0 && passEnd > passStart);
        String onePass = "GUARD_UID=10299; GUARD_LOG='" + log.getAbsolutePath() + "'; "
                + script.substring(passStart, passEnd)
                        .replace("/sys/fs/cgroup/apps/uid_$GUARD_UID", root.getAbsolutePath());

        Process proc = new ProcessBuilder("/bin/sh", "-c", onePass)
                .redirectErrorStream(true)
                .start();
        assertEquals(0, proc.waitFor());
        // The slice holds the loop only, so it must not touch the lock or start anything.
        assertFalse(new File(noBackup, RootFreezeGuard.LOCK_FILE).exists());
        String written = read(log);
        assertTrue(written.contains("thaw pid_200"));
        assertTrue(written.contains("thaw pid_300"));
        assertFalse(written.contains("pid_100"));
        assertFalse(written.contains("pid_400"));
        assertEquals("0\n", read(unfrozen));
        assertEquals("0\n", read(frozenNewline));
        assertEquals("0\n", read(frozenNoNewline));
        assertEquals("", read(empty));
    }

    @Test public void guardLeavesWhenTheFlagIsGone() throws Exception {
        Assume.assumeTrue("requires a POSIX shell", new File("/bin/sh").canExecute());
        File noBackup = folder.newFolder("no_backup");
        String script = RootFreezeGuard.guardScript(10299, noBackup.getAbsolutePath());
        // No guard.enable file, so the loop body never runs and the script exits immediately.
        Process proc = new ProcessBuilder("/bin/sh", "-c", script)
                .redirectErrorStream(true)
                .start();
        String output = read(proc);
        assertEquals(0, proc.waitFor());
        assertFalse(output.contains("start"));
        assertFalse(new File(noBackup, RootFreezeGuard.LOCK_FILE).exists());
    }

    @Test public void aSecondGuardLeavesWhileTheFirstHoldsTheLock() throws Exception {
        Assume.assumeTrue("requires a POSIX shell", new File("/bin/sh").canExecute());
        File noBackup = folder.newFolder("no_backup");
        assertTrue(new File(noBackup, RootFreezeGuard.ENABLE_FLAG).createNewFile());
        File lock = new File(noBackup, RootFreezeGuard.LOCK_FILE);
        // A live holder: this shell reports its own pid and then keeps running, so `kill -0` on the
        // recorded pid succeeds and the guard must back off without starting the app. The boot id
        // must match this boot, or the pid means nothing.
        Process holder = new ProcessBuilder("/bin/sh", "-c", "echo \"$$\"; exec sleep 60")
                .redirectErrorStream(true)
                .start();
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8));
            String holderPid = reader.readLine();
            assertTrue("The holder must report a pid", holderPid != null && !holderPid.isBlank());
            write(lock, holderPid + "\n" + currentBootId() + "\n");
            String script = RootFreezeGuard.guardScript(10299, noBackup.getAbsolutePath());
            Process proc = new ProcessBuilder("/bin/sh", "-c", script)
                    .redirectErrorStream(true)
                    .start();
            assertEquals(0, proc.waitFor());
            assertTrue("The lock must keep the recorded pid", lock.exists());
            assertEquals(holderPid + "\n" + currentBootId() + "\n", read(lock));
        } finally {
            holder.destroy();
        }
    }

    /**
     * Pids restart from low numbers, so a lock written in an earlier boot can name a live but
     * unrelated process. Without the boot id the guard would trust that pid and never start the app
     * again; with it the stale lock is recognised and taken over.
     */
    @Test public void aStaleLockFromAnEarlierBootIsTakenOver() throws Exception {
        Assume.assumeTrue("requires a POSIX shell", new File("/bin/sh").canExecute());
        File noBackup = folder.newFolder("no_backup");
        assertTrue(new File(noBackup, RootFreezeGuard.ENABLE_FLAG).createNewFile());
        File lock = new File(noBackup, RootFreezeGuard.LOCK_FILE);
        Process holder = new ProcessBuilder("/bin/sh", "-c", "echo \"$$\"; exec sleep 60")
                .redirectErrorStream(true)
                .start();
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8));
            String holderPid = reader.readLine();
            assertTrue(holderPid != null && !holderPid.isBlank());
            // A live pid, but not from this boot, so it cannot be the guard that wrote the lock.
            write(lock, holderPid + "\n" + "00000000-0000-0000-0000-000000000000\n");
            write(new File(noBackup, RootFreezeGuard.STATE_FILE), "{\"registered\":true}");
            String script = exitAfterOnePass(
                    RootFreezeGuard.guardScript(10299, noBackup.getAbsolutePath()));
            Process proc = new ProcessBuilder("/bin/sh", "-c", script)
                    .redirectErrorStream(true)
                    .start();
            assertEquals(0, proc.waitFor());
            // The gate let this shell through, so it took the lock over from the stale pid.
            assertTrue("A stale lock must be replaced",
                    !lock.exists() || !read(lock).startsWith(holderPid + "\n"));
            File log = new File(noBackup, RootFreezeGuard.LOG_FILE);
            assertTrue("The taken-over guard must run its loop", log.exists() && read(log).contains("start"));
        } finally {
            holder.destroy();
        }
    }

    @Test public void guardDoesNotRestartAfterTheBandWasRemoved() throws Exception {
        Assume.assumeTrue("requires a POSIX shell", new File("/bin/sh").canExecute());
        File noBackup = folder.newFolder("no_backup");
        assertTrue(new File(noBackup, RootFreezeGuard.ENABLE_FLAG).createNewFile());
        write(new File(noBackup, RootFreezeGuard.STATE_FILE), "{\"registered\":false}");
        String script = exitAfterOnePass(
                RootFreezeGuard.guardScript(10299, noBackup.getAbsolutePath()));
        Process proc = new ProcessBuilder("/bin/sh", "-c", script)
                .redirectErrorStream(true)
                .start();
        assertEquals(0, proc.waitFor());
        File log = new File(noBackup, RootFreezeGuard.LOG_FILE);
        assertFalse("An unregistered bridge must not be restarted",
                log.exists() && read(log).contains("start"));
    }

    /** The same script with every backoff turned into an exit, so a test needs one pass only. */
    private static String exitAfterOnePass(String script) {
        String shortened = script;
        for (int seconds : new int[] {(int) RootFreezeGuard.POLL_SECONDS, 20, 40, 90, 300}) {
            shortened = shortened.replace("sleep " + seconds + ";;", "exit 0;;");
        }
        return shortened;
    }

    private static String currentBootId() throws IOException {
        File bootId = new File("/proc/sys/kernel/random/boot_id");
        // Without procfs the shell reads nothing, so the guard compares against an empty value and
        // both sides must be empty for the lock to hold.
        return bootId.exists() ? read(bootId).trim() : "";
    }

    private static void write(File file, String text) throws IOException {
        FileOutputStream out = new FileOutputStream(file, false);
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } finally {
            out.close();
        }
    }

    private static String read(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int count;
            while ((count = in.read(chunk)) > 0) buffer.write(chunk, 0, count);
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            in.close();
        }
    }

    private static String read(Process proc) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int count;
        while ((count = proc.getInputStream().read(chunk)) > 0) buffer.write(chunk, 0, count);
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
