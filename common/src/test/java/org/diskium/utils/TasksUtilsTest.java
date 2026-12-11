package org.diskium.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.diskium.objects.BackupObj;
import org.diskium.objects.TaskObj;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

public class TasksUtilsTest {

    private File pluginDir;
    private File serverDir;

    @TempDir Path tempDir;

    @BeforeEach
    void setFiles() {
        serverDir = tempDir.resolve("server").toFile();
        pluginDir = tempDir.resolve("plugin").toFile();

        TasksUtils.setFiles(serverDir, pluginDir);
    }

    @Test
    void mkFiles() {
        assertTrue(TasksUtils.mkFiles());
        assertTrue(pluginDir.isDirectory());
        assertTrue(pluginDir.toPath().resolve("tasks.txt").toFile().isFile());
        assertTrue(pluginDir.toPath().resolve("backups.txt").toFile().isFile());
    }

    @Test
    void mkFilesWithExistingFiles() {
        assertTrue(TasksUtils.mkFiles());
        assertFalse(TasksUtils.mkFiles());
    }

    @Test
    void mkFilesWithContent() throws IOException {
        assertTrue(TasksUtils.mkFiles());

        Path tasksFile = pluginDir.toPath().resolve("tasks.txt");
        String content = "Test Content";
        Files.writeString(tasksFile, content);

        assertFalse(TasksUtils.mkFiles());

        String newContent = Files.readString(tasksFile);

        assertEquals(content, newContent);
    }

    @Test
    void getTasks() throws IOException {
        TasksUtils.mkFiles();

        Path original1 = tempDir.resolve("server/plugins/old.jar");
        Path original2 = tempDir.resolve("server/world/region/r.0.0.mca");
        Path replacement = tempDir.resolve("backup/r.0.0.mca");
        Files.createDirectories(original1.getParent());
        Files.createDirectories(original2.getParent());
        Files.createDirectories(replacement.getParent());
        Files.writeString(original1, "delete me");
        Files.writeString(original2, "source");
        Files.writeString(replacement, "replacement");

        Files.write(
                pluginDir.toPath().resolve("tasks.txt"),
                List.of(
                        original1.toString(), FileUtils.getSha(original1.toFile()), "1", "1",
                        original2.toString(), FileUtils.getSha(original2.toFile()), replacement.toString(),
                        FileUtils.getSha(replacement.toFile())));

        TaskObj[] tasks = TasksUtils.getTasks();

        assertEquals(2, tasks.length);

        assertAll(
                () -> assertTrue(tasks[0].getDelete()),
                () -> assertEquals(original1.toFile(), tasks[0].getFile()),
                () -> assertNull(tasks[0].getReplacementFile()),
                () -> assertEquals(TaskObj.Types.PLUGINS, tasks[0].getType()));

        assertAll(
                () -> assertFalse(tasks[1].getDelete()),
                () -> assertEquals(original2.toFile(), tasks[1].getFile()),
                () -> assertEquals(replacement.toFile(), tasks[1].getReplacementFile()),
                () -> assertEquals(TaskObj.Types.WORLD, tasks[1].getType()));
    }

    @Test
    void getTasksIgnoresIncompleteRecord() throws IOException {
        TasksUtils.mkFiles();

        Files.write(pluginDir.toPath().resolve("tasks.txt"), List.of("/some/file/without/mode"));

        assertEquals(0, TasksUtils.getTasks().length);
    }

    @Test
    void getBackupsReadsStoredBackups() throws IOException {
        TasksUtils.mkFiles();

        Path original = tempDir.resolve("server/world/region/r.0.0.mca");
        Path backup = tempDir.resolve("backup/r.0.0.mca");
        Files.createDirectories(original.getParent());
        Files.createDirectories(backup.getParent());
        Files.writeString(original, "backup content");
        Files.writeString(backup, "backup content");

        Files.write(
                pluginDir.toPath().resolve("backups.txt"),
                List.of(original.toString(), FileUtils.getSha(backup.toFile()), backup.toString()));

        BackupObj[] backups = TasksUtils.getBackups();

        assertEquals(1, backups.length);
        assertEquals(original.toFile(), backups[0].getFile());
        assertEquals(backup.toFile(), backups[0].getItself());
        assertEquals(TaskObj.Types.WORLD, backups[0].getType());
    }

    @Test
    void addStoresDeleteTask() throws IOException {
        TasksUtils.mkFiles();

        File file = tempDir.resolve("server/plugins/example.jar").toFile();
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(), "delete me");
        TaskObj task = new TaskObj(true, file, null, TaskObj.Types.PLUGINS);

        assertTrue(TasksUtils.add(task));

        assertEquals(
                List.of(file.toString(), task.getFileHash(), "1", "1"),
                Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")));
    }

    @Test
    void addRejectsTruncatedTaskRegistry() throws IOException {
        TasksUtils.mkFiles();
        Path file = tempDir.resolve("new-task.txt");
        Files.writeString(file, "new task");
        TaskObj task = new TaskObj(true, file.toFile(), null, TaskObj.Types.OTHER);
        Path registry = pluginDir.toPath().resolve("tasks.txt");
        Files.writeString(registry, "/incomplete/path");

        assertFalse(TasksUtils.add(task));
        assertEquals("/incomplete/path", Files.readString(registry));
    }

    @Test
    void addRejectsCompleteRecordWithoutFinalNewline() throws IOException {
        TasksUtils.mkFiles();
        Path file = tempDir.resolve("new-task.txt");
        Files.writeString(file, "new task");
        TaskObj task = new TaskObj(true, file.toFile(), null, TaskObj.Types.OTHER);
        Path registry = pluginDir.toPath().resolve("tasks.txt");
        String incompleteTerminator = String.join("\n", "/old/path", "old-hash", "1", "1");
        Files.writeString(registry, incompleteTerminator);

        assertFalse(TasksUtils.add(task));
        assertEquals(incompleteTerminator, Files.readString(registry));
    }

    @Test
    void addStoresReplacementTask() throws IOException {
        TasksUtils.mkFiles();

        File original = tempDir.resolve("server/world/region/r.0.0.mca").toFile();
        File replacement = tempDir.resolve("backup/r.0.0.mca").toFile();
        Files.createDirectories(original.toPath().getParent());
        Files.createDirectories(replacement.toPath().getParent());
        Files.writeString(original.toPath(), "source");
        Files.writeString(replacement.toPath(), "replacement");

        TaskObj task = new TaskObj(false, original, replacement, TaskObj.Types.WORLD);

        assertTrue(TasksUtils.add(task));

        assertEquals(
                List.of(
                        original.toString(), task.getFileHash(), replacement.toString(),
                        task.getReplacementFileHash()),
                Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")));
    }

    @Test
    void addStoresBackup() throws IOException {
        TasksUtils.mkFiles();

        File original = tempDir.resolve("server/world/region/r.0.0.mca").toFile();
        File backup = tempDir.resolve("backup/r.0.0.mca").toFile();

        Files.createDirectories(original.toPath().getParent());
        Files.createDirectories(backup.toPath().getParent());
        Files.writeString(original.toPath(), "region data");

        assertTrue(TasksUtils.add(new BackupObj(original, backup)));
        assertEquals("region data", Files.readString(backup.toPath()));
        assertEquals("region data", Files.readString(original.toPath()));

        assertEquals(
                List.of(original.toString(), FileUtils.getSha(original), backup.toString()),
                Files.readAllLines(pluginDir.toPath().resolve("backups.txt")));
    }

    @Test
    void addBackupRejectsTruncatedRegistry() throws IOException {
        TasksUtils.mkFiles();
        Path original = tempDir.resolve("original.mca");
        Path backup = tempDir.resolve("backup.mca");
        Files.writeString(original, "original");
        Path registry = pluginDir.toPath().resolve("backups.txt");
        Files.writeString(registry, "/incomplete/path");

        assertFalse(TasksUtils.add(new BackupObj(original.toFile(), backup.toFile())));
        assertEquals("/incomplete/path", Files.readString(registry));
        assertFalse(Files.exists(backup));
    }

    @Test
    void addBackupRejectsCompleteRecordWithoutFinalNewline() throws IOException {
        TasksUtils.mkFiles();
        Path original = tempDir.resolve("original.mca");
        Path backup = tempDir.resolve("backup.mca");
        Files.writeString(original, "original");
        Path registry = pluginDir.toPath().resolve("backups.txt");
        String incompleteTerminator = String.join("\n", "/old/path", "old-hash", "/old/backup");
        Files.writeString(registry, incompleteTerminator);

        assertFalse(TasksUtils.add(new BackupObj(original.toFile(), backup.toFile())));
        assertEquals(incompleteTerminator, Files.readString(registry));
        assertFalse(Files.exists(backup));
    }

    @Test
    void completeMovesReplacementTask() throws IOException {
        TasksUtils.mkFiles();
        Path original = tempDir.resolve("server/world/region/r.0.0.mca");
        Path replacement = tempDir.resolve("backup/r.0.0.mca");
        Files.createDirectories(original.getParent());
        Files.createDirectories(replacement.getParent());
        Files.writeString(original, "region data");
        Files.writeString(replacement, "old region");

        TaskObj task = new TaskObj(false, original.toFile(), replacement.toFile(), TaskObj.Types.WORLD);
        assertTrue(TasksUtils.add(task));

        TasksUtils.complete(new TaskObj[] {task});

        assertFalse(Files.exists(original));
        assertEquals("region data", Files.readString(replacement));
    }

    @Test
    void completeDeletesTaskFile() throws IOException {
        TasksUtils.mkFiles();
        Path file = Files.createFile(tempDir.resolve("delete-me.txt"));
        TaskObj task = new TaskObj(true, file.toFile(), null, TaskObj.Types.OTHER);
        assertTrue(TasksUtils.add(task));

        TasksUtils.complete(new TaskObj[] {task});

        assertFalse(Files.exists(file));
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")).isEmpty());
    }

    @Test
    void retriesDeleteFromQuarantineWithoutDeletingReplacement() throws IOException {
        TasksUtils.mkFiles();

        Path file = tempDir.resolve("delete-me.txt");
        Files.writeString(file, "same contents");
        TaskObj task = new TaskObj(true, file.toFile(), null, TaskObj.Types.OTHER);
        assertTrue(TasksUtils.add(task));

        Path quarantine = TasksUtils.deletionQuarantine(task);
        Files.move(file, quarantine);
        Files.writeString(file, "same contents");

        TaskObj[] pendingTasks = TasksUtils.getTasks();
        assertEquals(1, pendingTasks.length);
        TasksUtils.complete(pendingTasks);

        assertEquals("same contents", Files.readString(file));
        assertFalse(Files.exists(quarantine));
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")).isEmpty());
    }

    @Test
    void staleDeleteTaskDoesNotDeleteReplacementFile() throws IOException {
        TasksUtils.mkFiles();

        Path file = tempDir.resolve("delete-me.txt");
        Files.writeString(file, "original contents");
        TaskObj task = new TaskObj(true, file.toFile(), null, TaskObj.Types.OTHER);
        assertTrue(TasksUtils.add(task));

        Files.delete(file);
        Files.writeString(file, "replacement contents");

        TaskObj[] pendingTasks = TasksUtils.getTasks();
        assertEquals(0, pendingTasks.length);
        TasksUtils.complete(pendingTasks);

        assertEquals("replacement contents", Files.readString(file));
    }

    @Test
    void removeReturnsFalseWhenTaskIsNotRegistered() throws IOException {
        TasksUtils.mkFiles();
        Path file = Files.createFile(tempDir.resolve("not-registered.txt"));
        TaskObj task = new TaskObj(true, file.toFile(), null, TaskObj.Types.OTHER);

        assertFalse(TasksUtils.remove(task));
    }

    @Test
    void completeRestoresBackup() throws IOException {
        TasksUtils.mkFiles();

        Path original = tempDir.resolve("server/world/region/r.0.0.mca");
        Path backup = tempDir.resolve("backup/r.0.0.mca");
        Files.createDirectories(original.getParent());
        Files.createDirectories(backup.getParent());
        Files.writeString(original, "backup data");
        Files.writeString(backup, "backup data");
        String backupHash = FileUtils.getSha(backup.toFile());
        BackupObj backupObj = new BackupObj(original.toFile(), backup.toFile(), backupHash);
        Files.writeString(original, "old data");
        Files.write(
                pluginDir.toPath().resolve("backups.txt"),
                List.of(original.toString(), backupHash, backup.toString()));

        assertTrue(TasksUtils.restore(backupObj));
        assertEquals(1, TasksUtils.getBackups().length);
        TaskObj[] tasks = TasksUtils.getTasks();
        assertEquals(1, tasks.length);
        assertEquals(TaskObj.Types.BACKUP, tasks[0].getType());
        TasksUtils.complete(tasks);

        assertFalse(Files.exists(backup));
        assertEquals("backup data", Files.readString(original));
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("backups.txt")).isEmpty());
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")).isEmpty());
    }

    @Test
    void completeRestoresBackupWhenDestinationParentsWereRemoved() throws IOException {
        TasksUtils.mkFiles();
        Path original = serverDir.toPath().resolve("plugins/Example/config.yml");
        Path backup = tempDir.resolve("backup.yml");
        Files.createDirectories(original.getParent());
        Files.writeString(original, "backup data");
        assertTrue(TasksUtils.add(new BackupObj(original.toFile(), backup.toFile())));
        Files.delete(original);
        Files.delete(original.getParent());
        Files.delete(original.getParent().getParent());

        assertTrue(TasksUtils.restore(TasksUtils.getBackups()[0]));
        assertFalse(Files.exists(original.getParent()));
        TasksUtils.complete(TasksUtils.getTasks());

        assertEquals("backup data", Files.readString(original));
        assertFalse(Files.exists(backup));
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("backups.txt")).isEmpty());
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")).isEmpty());
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void completeKeepsBackupWhenMissingDestinationParentLeadsOutsideServer() throws IOException {
        TasksUtils.mkFiles();
        Path plugins = Files.createDirectories(serverDir.toPath().resolve("plugins"));
        Path original = plugins.resolve("Example/config.yml");
        Path backup = tempDir.resolve("backup.yml");
        Files.createDirectory(original.getParent());
        Files.writeString(original, "backup data");
        assertTrue(TasksUtils.add(new BackupObj(original.toFile(), backup.toFile())));
        Files.delete(original);
        Files.delete(original.getParent());
        assertTrue(TasksUtils.restore(TasksUtils.getBackups()[0]));

        Path outside = Files.createDirectory(tempDir.resolve("outside"));
        Files.delete(plugins);
        Files.createSymbolicLink(plugins, outside);
        TasksUtils.complete(TasksUtils.getTasks());

        assertFalse(Files.exists(outside.resolve("Example")));
        assertEquals("backup data", Files.readString(backup));
        assertEquals(1, TasksUtils.getBackups().length);
        assertEquals(1, TasksUtils.getTasks().length);
    }

    @Test
    void completeFinishesRestoreCleanupAfterRestart() throws IOException {
        TasksUtils.mkFiles();

        Path original = tempDir.resolve("original.txt");
        Path backup = Files.writeString(tempDir.resolve("backup.txt"), "backup data");
        String backupHash = FileUtils.getSha(backup.toFile());
        Path backupRegistry = pluginDir.toPath().resolve("backups.txt");
        Files.write(backupRegistry, List.of(original.toString(), backupHash, backup.toString()));

        assertTrue(TasksUtils.restore(new BackupObj(original.toFile(), backup.toFile(), backupHash)));
        assertEquals(1, TasksUtils.getTasks().length);
        Files.move(backup, original);

        TaskObj[] pendingCleanup = TasksUtils.getTasks();
        assertEquals(1, pendingCleanup.length);
        TasksUtils.complete(pendingCleanup);

        assertEquals("backup data", Files.readString(original));
        assertTrue(Files.readAllLines(backupRegistry).isEmpty());
        assertTrue(Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")).isEmpty());
    }

    @Test
    void completeRejectsBackupModifiedAfterRestoreWasQueued() throws IOException {
        TasksUtils.mkFiles();

        Path original = tempDir.resolve("server/world/region/r.0.0.mca");
        Path backup = tempDir.resolve("backup/r.0.0.mca");
        Files.createDirectories(original.getParent());
        Files.createDirectories(backup.getParent());
        Files.writeString(original, "valid backup");
        Files.writeString(backup, "valid backup");
        String backupHash = FileUtils.getSha(backup.toFile());
        BackupObj backupObj = new BackupObj(original.toFile(), backup.toFile(), backupHash);
        Files.writeString(original, "good destination");
        Path registry = pluginDir.toPath().resolve("backups.txt");
        Files.write(registry, List.of(original.toString(), backupHash, backup.toString()));

        assertTrue(TasksUtils.restore(backupObj));
        Files.writeString(backup, "corrupt backup");
        TaskObj[] tasks = TasksUtils.getTasks();

        assertEquals(0, tasks.length);
        assertEquals("good destination", Files.readString(original));
        assertEquals("corrupt backup", Files.readString(backup));
        assertEquals(List.of(original.toString(), backupHash, backup.toString()), Files.readAllLines(registry));
        assertEquals(4, Files.readAllLines(pluginDir.toPath().resolve("tasks.txt")).size());
    }

    @Test
    void removeDeletesOnlySelectedTask() throws IOException {
        TasksUtils.mkFiles();

        File first = tempDir.resolve("first.jar").toFile();
        File removed = tempDir.resolve("removed.jar").toFile();
        File last = tempDir.resolve("last.jar").toFile();
        Files.writeString(first.toPath(), "first");
        Files.writeString(removed.toPath(), "removed");
        Files.writeString(last.toPath(), "last");
        TaskObj removeTask = new TaskObj(true, removed, null, TaskObj.Types.OTHER);
        Path tasksFile = pluginDir.toPath().resolve("tasks.txt");
        Files.write(
                tasksFile,
                List.of(
                        first.toString(), FileUtils.getSha(first), "1", "1",
                        removed.toString(), removeTask.getFileHash(), "1", "1",
                        last.toString(), FileUtils.getSha(last), "1", "1"));

        TasksUtils.remove(removeTask);

        assertEquals(
                List.of(first.toString(), FileUtils.getSha(first), "1", "1", last.toString(),
                        FileUtils.getSha(last), "1", "1"),
                Files.readAllLines(tasksFile));
    }

    @Test
    void removeDeletesOnlySelectedBackup() throws IOException {
        TasksUtils.mkFiles();

        File original = tempDir.resolve("original.mca").toFile();
        File oldBackup = tempDir.resolve("old.backup").toFile();
        File newBackup = tempDir.resolve("new.backup").toFile();
        Files.writeString(original.toPath(), "same original");
        Files.writeString(oldBackup.toPath(), "old version");
        Files.writeString(newBackup.toPath(), "new version");
        String oldHash = FileUtils.getSha(oldBackup);
        String newHash = FileUtils.getSha(newBackup);
        Path backupsFile = pluginDir.toPath().resolve("backups.txt");
        Files.write(
                backupsFile,
                List.of(
                        original.toString(), oldHash, oldBackup.toString(),
                        original.toString(), newHash, newBackup.toString()));

        TasksUtils.remove(new BackupObj(original, newBackup, newHash));

        assertEquals(
                List.of(original.toString(), oldHash, oldBackup.toString()),
                Files.readAllLines(backupsFile));
    }

    @Test
    void getTypeRecognizesAllSupportedTypes() {
        assertAll(
                () ->
                        assertEquals(
                                TaskObj.Types.PLUGINS,
                                TasksUtils.getType(tempDir.resolve("server/plugins/example.jar").toFile())),
                () ->
                        assertEquals(
                                TaskObj.Types.WORLD,
                                TasksUtils.getType(tempDir.resolve("server/world/region/r.0.0.mca").toFile())),
                () ->
                        assertEquals(
                                TaskObj.Types.LOGS,
                                TasksUtils.getType(tempDir.resolve("server/logs/latest.log").toFile())),
                () ->
                        assertEquals(
                                TaskObj.Types.OTHER,
                                TasksUtils.getType(tempDir.resolve("server/server.properties").toFile())));
    }

    @Test
    void setFilesChangesServerAndPluginDirectories() {
        File otherServerDir = tempDir.resolve("other-server").toFile();
        File otherPluginDir = tempDir.resolve("other-plugin").toFile();

        TasksUtils.setFiles(otherServerDir, otherPluginDir);

        assertTrue(TasksUtils.mkFiles());
        assertTrue(otherPluginDir.toPath().resolve("tasks.txt").toFile().isFile());
        assertTrue(otherPluginDir.toPath().resolve("backups.txt").toFile().isFile());
        assertEquals(
                TaskObj.Types.PLUGINS,
                TasksUtils.getType(otherServerDir.toPath().resolve("plugins/example.jar").toFile()));
    }
}
