package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/**
 * Read-only streaming audit of a universe's snapshot archive.
 * It never builds an archive-wide list or mutates/deletes any files.
 */
public final class PlanetChunkSnapshotArchiveAuditor {
    private PlanetChunkSnapshotArchiveAuditor() {
    }

    public static AuditResult audit(Path archiveRoot, UUID universeId)
            throws IOException, InterruptedException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(universeId, "universeId");
        Path root = archiveRoot.toAbsolutePath().normalize();
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(root, universeId);
        PlanetChunkPayloadStore payloadStore = new PlanetChunkPayloadStore(root, universeId);
        MutableAudit counters = new MutableAudit();

        journal.scanStreaming(new PlanetChunkSnapshotJournal.ScanListener() {
            @Override
            public void onRecord(PlanetChunkSnapshotJournal.SnapshotRecord record) {
                counters.journalRecords++;
                try {
                    SnapshotPayloadVerifier.verify(payloadStore, record);
                    counters.verifiedPayloadPairs++;
                } catch (IOException | RuntimeException invalidPayload) {
                    counters.invalidPayloadPairs++;
                }
            }

            @Override
            public void onIssue(PlanetChunkSnapshotJournal.ScanIssue issue) {
                counters.journalIssues++;
            }
        });
        scanPayloadFiles(root, universeId, journal, counters);
        return counters.toResult();
    }

    private static void scanPayloadFiles(
            Path root,
            UUID universeId,
            PlanetChunkSnapshotJournal journal,
            MutableAudit counters
    ) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Snapshot archive root is not a directory.");
        }

        try (DirectoryStream<Path> planetDirectories = Files.newDirectoryStream(root)) {
            for (Path planetDirectory : planetDirectories) {
                String directoryName = planetDirectory.getFileName().toString();
                if (".snapshot-journal".equals(directoryName)) {
                    continue;
                }
                if (Files.isSymbolicLink(planetDirectory)) {
                    counters.unsafeEntries++;
                    continue;
                }
                if (!Files.isDirectory(planetDirectory, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }

                UUID planetId;
                try {
                    planetId = UUID.fromString(directoryName);
                    if (!planetId.toString().equals(directoryName)) {
                        throw new IllegalArgumentException("Planet directory UUID is not canonical.");
                    }
                } catch (IllegalArgumentException malformedDirectory) {
                    counters.malformedPayloadEntries++;
                    continue;
                }

                try (DirectoryStream<Path> files = Files.newDirectoryStream(planetDirectory)) {
                    for (Path file : files) {
                        String name = file.getFileName().toString();
                        if (Files.isSymbolicLink(file)) {
                            if (name.endsWith(".ncp") || name.endsWith(".tmp")) {
                                counters.unsafeEntries++;
                            }
                            continue;
                        }
                        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                            continue;
                        }
                        if (name.endsWith(".tmp")) {
                            counters.temporaryFiles++;
                            continue;
                        }
                        if (!name.endsWith(".ncp")) {
                            continue;
                        }

                        int separator = name.indexOf('_');
                        if (separator <= 0 || separator != name.lastIndexOf('_')) {
                            counters.malformedPayloadEntries++;
                            continue;
                        }
                        String xText = name.substring(0, separator);
                        String zText = name.substring(separator + 1, name.length() - 4);
                        int x;
                        int z;
                        try {
                            x = Integer.parseInt(xText);
                            z = Integer.parseInt(zText);
                            if (!Integer.toString(x).equals(xText) || !Integer.toString(z).equals(zText)) {
                                throw new NumberFormatException("Chunk coordinates are not canonical integers.");
                            }
                        } catch (NumberFormatException malformedCoordinates) {
                            counters.malformedPayloadEntries++;
                            continue;
                        }

                        counters.payloadFiles++;
                        PlanetChunkAddress address = new PlanetChunkAddress(universeId, planetId, x, z);
                        Path journalFile = journal.filePathFor(address);
                        if (!Files.isRegularFile(journalFile, LinkOption.NOFOLLOW_LINKS)) {
                            counters.orphanPayloadFiles++;
                        }
                    }
                } catch (IOException unreadableDirectory) {
                    counters.unreadableDirectories++;
                }
            }
        }
    }

    private static final class MutableAudit {
        private long journalRecords;
        private long journalIssues;
        private long verifiedPayloadPairs;
        private long invalidPayloadPairs;
        private long payloadFiles;
        private long orphanPayloadFiles;
        private long malformedPayloadEntries;
        private long unsafeEntries;
        private long temporaryFiles;
        private long unreadableDirectories;

        private AuditResult toResult() {
            return new AuditResult(journalRecords, journalIssues, verifiedPayloadPairs,
                    invalidPayloadPairs, payloadFiles, orphanPayloadFiles,
                    malformedPayloadEntries, unsafeEntries, temporaryFiles, unreadableDirectories);
        }
    }

    public record AuditResult(
            long journalRecords,
            long journalIssues,
            long verifiedPayloadPairs,
            long invalidPayloadPairs,
            long payloadFiles,
            long orphanPayloadFiles,
            long malformedPayloadEntries,
            long unsafeEntries,
            long temporaryFiles,
            long unreadableDirectories
    ) {
        public AuditResult {
            if (journalRecords < 0L || journalIssues < 0L || verifiedPayloadPairs < 0L
                    || invalidPayloadPairs < 0L || payloadFiles < 0L || orphanPayloadFiles < 0L
                    || malformedPayloadEntries < 0L || unsafeEntries < 0L || temporaryFiles < 0L
                    || unreadableDirectories < 0L
                    || verifiedPayloadPairs + invalidPayloadPairs != journalRecords
                    || orphanPayloadFiles > payloadFiles) {
                throw new IllegalArgumentException("Snapshot archive audit counters are invalid.");
            }
        }
    }
}
