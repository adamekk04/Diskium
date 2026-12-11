package org.diskium.utils;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.diskium.MultiplatformLogger;
import org.diskium.mca.Parser;
import org.diskium.objects.BackupObj;
import org.diskium.objects.TaskObj;

public class TasksUtils {

    /*
    tasks.txt has this format:
    file
    sha of file
    replacementFile or '1', if its deletion task
    sha of replacementFile, BACKUP:<destination hash or empty>, or '1' for deletion

    backups.txt has this format:
    file
    sha of file
    destination
     */

    private static File serverRoot;
    private static File pluginFile;
    private static final String BACKUP_PREFIX = "BACKUP:";

    /**
     * Creates the plugin directory and any missing {@code backups.txt} or {@code tasks.txt} files.
     *
     * @return {@code true} if at least one registry file was created and no I/O error occurred;
     * {@code false} if both files already existed or creation failed
     */
    public static boolean mkFiles() {
        boolean buffer = false;

        if (!pluginFile.exists()) {
            if (!pluginFile.mkdirs()) {
                MultiplatformLogger.error("Could not create plugin directory");
                return false;
            }
        }

        File backups = new File(pluginFile, "backups.txt");
        File tasks = new File(pluginFile, "tasks.txt");

        try {
            if (!backups.exists()) {
                buffer = backups.createNewFile();
            }

            if (!tasks.exists()) {
                buffer = tasks.createNewFile();
            }
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while creating new files", e);
            return false;
        }

        return buffer;
    }

    /**
     * Fetches all tasks from {@code tasks.txt}
     *
     * @return Array of {@code TaskObj}
     */
    public static TaskObj[] getTasks() {
        List<TaskObj> tasks = new ArrayList<>();
        File taskFile = new File(pluginFile, "tasks.txt");

        try (BufferedReader br = new BufferedReader(new FileReader(taskFile))) {
            String pathLine;

            while ((pathLine = br.readLine()) != null) {
                File path = new File(pathLine);
                String sha = br.readLine();
                String mode = br.readLine();
                String sha2 = br.readLine();

                if (sha == null || mode == null || sha2 == null) {
                    MultiplatformLogger.error("tasks.txt may be corrupted.");
                    return tasks.toArray(TaskObj[]::new);
                }

                if (mode.equals("1")) {
                    TaskObj task = new TaskObj(true, path, null, sha, getType(path));

                    if (Objects.equals(task.getFileHash(), FileUtils.getSha(path))
                            || Files.exists(deletionQuarantine(task))) {
                        tasks.add(task);
                    } else {
                        MultiplatformLogger.warn("Invalid sha of task " + task);
                    }
                } else if (sha2.startsWith(BACKUP_PREFIX)) {
                    String destinationHash = sha2.substring(BACKUP_PREFIX.length());
                    TaskObj task = new TaskObj(false, path, new File(mode), sha, destinationHash.isEmpty()
                            ? null : destinationHash, TaskObj.Types.BACKUP);

                    if (backupReadyToMove(task) || backupAlreadyMoved(task)) {
                        tasks.add(task);
                    } else {
                        MultiplatformLogger.warn("Backup restore files no longer match the task: " + task);
                    }
                } else {
                    TaskObj task = new TaskObj(false, path, new File(mode), getType(path));

                    if (Objects.equals(task.getFileHash(), sha)
                            && Objects.equals(task.getReplacementFileHash(), sha2)) {
                        tasks.add(task);
                    } else {
                        MultiplatformLogger.warn("Invalid sha of task " + task);
                    }
                }
            }

            return tasks.toArray(TaskObj[]::new);
        } catch (SecurityException e) {
            MultiplatformLogger.error("Cannot access tasks.txt due to security reasons.");
        } catch (FileNotFoundException e) {
            MultiplatformLogger.warn("File tasks.txt do not exist, creating a new one");
            mkFiles();
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while getting tasks from tasks.txt", e);
        }
        return new TaskObj[0];
    }

    /**
     * Fetches all backups from {@code backups.txt}
     *
     * @return Array of {@code BackupObj}
     */
    public static BackupObj[] getBackups() {
        List<BackupObj> backups = new ArrayList<>();
        File backupFile = new File(pluginFile, "backups.txt");

        try (BufferedReader br = new BufferedReader(new FileReader(backupFile))) {
            String fileLine;
            String fileLineHash;
            String itselfLine;

            while ((fileLine = br.readLine()) != null
                    && (fileLineHash = br.readLine()) != null
                    && (itselfLine = br.readLine()) != null) {
                File path = new File(fileLine);
                File itself = new File(itselfLine);
                BackupObj backup = new BackupObj(path, itself, fileLineHash);

                if (Objects.equals(FileUtils.getSha(backup.getItself()), fileLineHash)) {
                    backups.add(backup);
                } else {
                    MultiplatformLogger.warn("Invalid sha of backup " + backup);
                }
            }

            return backups.toArray(BackupObj[]::new);
        } catch (SecurityException e) {
            MultiplatformLogger.error("Cannot access backups.txt due to security reasons.");
        } catch (FileNotFoundException e) {
            MultiplatformLogger.warn("File backups.txt do not exist, creating a new one");
            mkFiles();
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while getting backups from backups.txt", e);
        }
        return new BackupObj[0];
    }

    /**
     * Adds a task into {@code tasks.txt}.
     *
     * @param task Task you want to add.
     * @return Whether the action was successful
     */
    public static boolean add(TaskObj task) {
        if (task.getFile().toString().contains("\n") || (task.getReplacementFile() != null && task.getReplacementFile().toString().contains("\n"))) {
            MultiplatformLogger.error("Cannot add new task, because file contains line break.");
            return false;
        }

        File taskFile = new File(pluginFile, "tasks.txt");

        if (!hasCompleteRecords(taskFile.toPath(), 4)) {
            return false;
        }

        try (FileWriter fw = new FileWriter(taskFile, true)) {
            fw.write(task.getFile().toString());
            fw.write(System.lineSeparator());
            fw.write(task.getFileHash());
            fw.write(System.lineSeparator());

            if (task.getDelete()) {
                fw.write("1");
                fw.write(System.lineSeparator());
                fw.write("1");
            } else {
                fw.write(task.getReplacementFile().toString());
                fw.write(System.lineSeparator());
                fw.write(registryReplacementHash(task));
            }

            fw.write(System.lineSeparator());
            return true;
        } catch (SecurityException e) {
            MultiplatformLogger.error("Cannot access tasks.txt due to security reasons.");
        } catch (FileNotFoundException e) {
            MultiplatformLogger.warn("File tasks.txt do not exist, creating a new one");
            mkFiles();
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while adding backups to tasks.txt", e);
        }
        return false;
    }

    private static boolean hasCompleteRecords(Path registry, int recordSize) {
        try {
            byte[] contents = Files.readAllBytes(registry);
            if (contents.length > 0
                    && contents[contents.length - 1] != '\n'
                    && contents[contents.length - 1] != '\r') {
                MultiplatformLogger.error(registry.getFileName() + " has no final line separator; refusing to append.");
                return false;
            }
            if (Files.readAllLines(registry).size() % recordSize != 0) {
                MultiplatformLogger.error(registry.getFileName() + " may be corrupted; refusing to append.");
                return false;
            }
            return true;
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while reading " + registry.getFileName(), e);
            return false;
        }
    }

    /**
     * Adds a backup into {@code backups.txt} and creates a backup of that file.
     *
     * @param backup Backup you want to add.
     * @return Whether the action was successful
     */
    public static boolean add(BackupObj backup) {
        if (backup.getFile().toString().contains("\n") || backup.getItself().toString().contains("\n")) {
            MultiplatformLogger.error("Cannot add new backup, because file contains line break.");
            return false;
        }

        File backupFile = new File(pluginFile, "backups.txt");

        if (!hasCompleteRecords(backupFile.toPath(), 3)) {
            return false;
        }

        if (!FileUtils.copy(backup.getFile(), backup.getItself())) {
            return false;
        }
        if (!Objects.equals(backup.getFileHash(), FileUtils.getSha(backup.getItself()))) {
            FileUtils.forceDel(backup.getItself());
            MultiplatformLogger.warn("Corrupted backup got deleted");
            return false;
        }

        try (FileWriter fw = new FileWriter(backupFile, true)) {
            fw.write(backup.getFile().toString());
            fw.write(System.lineSeparator());
            fw.write(backup.getFileHash());
            fw.write(System.lineSeparator());
            fw.write(backup.getItself().toString());
            fw.write(System.lineSeparator());

            return true;
        } catch (SecurityException e) {
            MultiplatformLogger.error("Cannot access backups.txt due to security reasons.");
        } catch (FileNotFoundException e) {
            MultiplatformLogger.warn("File backups.txt do not exist, creating a new one");
            mkFiles();
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while adding tasks to backups.txt", e);
        }
        return false;
    }

    /**
     * Executes each deletion or move and then removes its task record.
     *
     * @param tasks the tasks to execute
     */
    public static void complete(TaskObj[] tasks) {
        for (TaskObj task : tasks) {
            if (task.getDelete()) {
                Path quarantine = deletionQuarantine(task);
                try {
                    if (!Files.exists(quarantine)) {
                        if (!Objects.equals(task.getFileHash(), FileUtils.getSha(task.getFile()))) {
                            continue;
                        }
                        Files.move(task.getFile().toPath(), quarantine);
                    }

                    if (remove(task)) {
                        if (!FileUtils.forceDel(quarantine.toFile())) {
                            MultiplatformLogger.warn("Couldn't delete quarantined task file: " + quarantine);
                        }
                    } else {
                        MultiplatformLogger.error(
                                "File moved to deletion quarantine, but task remains registered: " + task);
                    }
                } catch (IOException | SecurityException e) {
                    MultiplatformLogger.error("Couldn't move task file to deletion quarantine: " + task, e);
                }
                continue;
            }

            if (task.getType() == TaskObj.Types.BACKUP) {
                completeBackupRestore(task);
                continue;
            }

            if (Objects.equals(task.getFileHash(), FileUtils.getSha(task.getFile()))
                    && Objects.equals(task.getReplacementFileHash(), FileUtils.getSha(task.getReplacementFile()))) {
                boolean success;

                File modifiedRegion = task.getFile();
                File region = task.getReplacementFile();

                if (!Parser.areModified(region, modifiedRegion)) {
                    success = FileUtils.move(task.getFile(), task.getReplacementFile());
                } else {
                    success = false;
                }

                if (success && !remove(task)) {
                    MultiplatformLogger.error("Task completed, but couldn't remove it from tasks.txt: " + task);
                }
            }
        }
    }

    private static boolean backupReadyToMove(TaskObj task) {
        File destination = task.getReplacementFile();
        String oldHash = task.getReplacementFileHash();

        return Files.isRegularFile(task.getFile().toPath())
                && task.getFileHash().equals(FileUtils.getSha(task.getFile()))
                && (oldHash == null ? Files.notExists(destination.toPath())
                        : oldHash.equals(FileUtils.getSha(destination)));
    }

    private static boolean backupAlreadyMoved(TaskObj task) {
        File destination = task.getReplacementFile();

        return Files.notExists(task.getFile().toPath())
                && Files.isRegularFile(destination.toPath())
                && task.getFileHash().equals(FileUtils.getSha(destination));
    }

    private static void completeBackupRestore(TaskObj task) {
        File destination = task.getReplacementFile();
        File source = task.getFile();

        if (!backupAlreadyMoved(task)) {
            if (!backupReadyToMove(task)) {
                MultiplatformLogger.warn("Backup restore files no longer match the task: " + task);
                return;
            }
            if (task.getReplacementFileHash() != null && destination.getName().endsWith(".mca")
                    && Parser.areModified(destination, source)) {
                return;
            }

            Path parent = destination.toPath().toAbsolutePath().getParent();

            try {
                createMissingRestoreParent(parent);
            } catch (IOException | SecurityException e) {
                MultiplatformLogger.error("Couldn't prepare restore directory " + parent + ": " + e.getMessage());
                return;
            }

            if (!FileUtils.move(source, destination)) {
                return;
            }
        }

        if (!remove(new BackupObj(destination, source, task.getFileHash())) || !remove(task)) {
            MultiplatformLogger.error("Backup restored, but its registry cleanup is still pending: " + task);
        }
    }

    private static void createMissingRestoreParent(Path parent) throws IOException {
        if (parent == null) {
            throw new IOException("Restore destination has no parent directory.");
        }
        if (Files.isDirectory(parent)) {
            return;
        }

        Path ancestor = parent;
        while (Files.notExists(ancestor, LinkOption.NOFOLLOW_LINKS)) {
            if (ancestor.endsWith("..")) {
                throw new IOException("Restore directory traverses a missing parent.");
            }
            ancestor = ancestor.getParent();
        }
        if (!ancestor.toRealPath().startsWith(serverRoot.toPath().toRealPath())) {
            throw new IOException("Cannot create restore directories outside the server directory.");
        }

        Files.createDirectories(parent);
    }

    private static String registryReplacementHash(TaskObj task) {
        if (task.getDelete()) {
            return "1";
        }

        String hash = task.getReplacementFileHash();
        return task.getType() == TaskObj.Types.BACKUP ? BACKUP_PREFIX + Objects.toString(hash, "") : hash;
    }

    /**
     * Removes a task from {@code tasks.txt}.
     *
     * @param task The task you want to remove.
     */
    public static boolean remove(TaskObj task) {
        Path taskFile = new File(pluginFile, "tasks.txt").toPath();

        try {
            List<String> lines = Files.readAllLines(taskFile);
            String mode = task.getDelete() ? "1" : task.getReplacementFile().toString();
            String replacementHash = registryReplacementHash(task);

            for (int i = 0; i + 3 < lines.size(); i += 4) {
                if (Objects.equals(lines.get(i), task.getFile().toString())
                        && Objects.equals(lines.get(i + 1), task.getFileHash())
                        && Objects.equals(lines.get(i + 2), mode)
                        && Objects.equals(lines.get(i + 3), replacementHash)) {
                    lines.subList(i, i + 4).clear();
                    rewriteRegistry(taskFile, lines);
                    return true;
                }
            }

            return false;
        } catch (SecurityException e) {
            MultiplatformLogger.error("Cannot remove task from tasks.txt, due to security reasons.");
        } catch (FileNotFoundException e) {
            MultiplatformLogger.warn("File tasks.txt do not exist, creating a new one");
            mkFiles();
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while removing task from tasks.txt.", e);
        }
        return false;
    }

    private static void rewriteRegistry(Path registry, List<String> lines) throws IOException {
        Path temporaryFile = Files.createTempFile(registry.getParent(), "." + registry.getFileName(), ".tmp");
        try {
            Files.write(temporaryFile, lines);
            try {
                Files.move(temporaryFile, registry, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporaryFile, registry, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    static Path deletionQuarantine(TaskObj task) {
        String id = UUID.nameUUIDFromBytes(
                        (task.getFile().getAbsolutePath() + "\n" + task.getFileHash())
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .toString();
        Path file = task.getFile().toPath();
        return file.resolveSibling(file.getFileName() + ".diskium-delete-" + id);
    }

    /**
     * Removes a backup from {@code backups.txt}.
     *
     * @param backup The backup you want to remove.
     */
    public static boolean remove(BackupObj backup) {
        Path backupFile = new File(pluginFile, "backups.txt").toPath();

        try {
            List<String> lines = Files.readAllLines(backupFile);

            for (int i = 0; i + 2 < lines.size(); i += 3) {
                if (Objects.equals(lines.get(i), backup.getFile().toString())
                        && Objects.equals(lines.get(i + 1), backup.getFileHash())
                        && Objects.equals(lines.get(i + 2), backup.getItself().toString())) {
                    lines.subList(i, i + 3).clear();
                    rewriteRegistry(backupFile, lines);
                    return true;
                }
            }

            return true;
        } catch (SecurityException e) {
            MultiplatformLogger.error("Cannot remove backup from backups.txt, due to security reasons.");
        } catch (FileNotFoundException e) {
            MultiplatformLogger.warn("File backups.txt do not exist, creating a new one");
            mkFiles();
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while removing backup from backups.txt.", e);
        }

        return false;
    }

    /**
     * Restores a backup. It checks, if hash of the backup is correct.
     *
     * @param backup A backup you want to restore.
     */
    public static boolean restore(BackupObj backup) {
        if (!backup.getFileHash().equals(FileUtils.getSha(backup.getItself()))) {
            MultiplatformLogger.warn("Hash of " + backup + " is wrong.");
            return false;
        }

        File destination = backup.getFile();
        String destinationHash = null;
        if (!Files.notExists(destination.toPath())) {
            destinationHash = FileUtils.getSha(destination);
            if (destinationHash == null) {
                return false;
            }
        }

        TaskObj task = new TaskObj(
                false,
                backup.getItself(),
                destination,
                backup.getFileHash(),
                destinationHash,
                TaskObj.Types.BACKUP
        );

        return add(task);
    }

    /**
     * Classifies a path by its location or filename suffix.
     *
     * @param file the path to classify
     * @return {@code PLUGINS} for paths starting with the plugins directory, {@code WORLD} for the
     * {@code .mca} suffix, {@code LOGS} for paths starting with the logs directory, or {@code
     * OTHER}
     */
    public static TaskObj.Types getType(File file) {
        if (file.getPath().startsWith(new File(serverRoot, "plugins").toString()))
            return TaskObj.Types.PLUGINS;
        if (file.getPath().endsWith(".mca")) return TaskObj.Types.WORLD;
        if (file.getPath().startsWith(new File(serverRoot, "logs").toString()))
            return TaskObj.Types.LOGS;
        else return TaskObj.Types.OTHER;
    }

    /**
     * Sets server directory and plugin directory.
     *
     * @param serverDir Server directory.
     * @param pluginDir Plugin directory.
     */
    public static void setFiles(File serverDir, File pluginDir) {
        serverRoot = serverDir;
        pluginFile = pluginDir;
    }
}
