package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotJournalTest {
    private static final UUID UNIVERSE =
            UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_PLANET =
            UUID.fromString("30000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void journalIntentRoundTripsCompleteSnapshotMetadata() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -12, 37);
        byte[] payload = new byte[]{1, 2, 3, 4, 5};
        PlanetChunkSnapshotJournal.SnapshotRecord expected = recordFor(address, payload);

        journal.writeIntent(expected);
        var actual = journal.read(address);

        assertTrue(journal.hasRecord(address));
        assertTrue(actual.isPresent());
        assertEquals(expected, actual.orElseThrow());
    }

    @Test
    void recordsAreIsolatedByPlanetAndLogicalChunk() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress first = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        PlanetChunkAddress otherPlanet = new PlanetChunkAddress(UNIVERSE, OTHER_PLANET, 0, 0);
        PlanetChunkAddress otherChunk = new PlanetChunkAddress(UNIVERSE, PLANET, 1, 0);

        journal.writeIntent(recordFor(first, new byte[]{1}));
        journal.writeIntent(recordFor(otherPlanet, new byte[]{2}));
        journal.writeIntent(recordFor(otherChunk, new byte[]{3}));

        assertNotEquals(journal.filePathFor(first), journal.filePathFor(otherPlanet));
        assertNotEquals(journal.filePathFor(first), journal.filePathFor(otherChunk));
        assertEquals(recordFor(first, new byte[]{1}), journal.read(first).orElseThrow());
        assertEquals(recordFor(otherPlanet, new byte[]{2}), journal.read(otherPlanet).orElseThrow());
        assertEquals(recordFor(otherChunk, new byte[]{3}), journal.read(otherChunk).orElseThrow());
    }

    @Test
    void rewritingOneChunkReplacesItsRecordWithoutTemporaryFiles() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 5, 6);
        journal.writeIntent(recordFor(address, new byte[]{1, 2}));
        PlanetChunkSnapshotJournal.SnapshotRecord replacement = recordFor(address, new byte[]{7, 8, 9});

        journal.writeIntent(replacement);

        assertEquals(replacement, journal.read(address).orElseThrow());
        try (var files = Files.list(journal.filePathFor(address).getParent())) {
            var storedFiles = files.toList();
            assertEquals(1, storedFiles.size());
            assertTrue(storedFiles.get(0).getFileName().toString().endsWith(".txn"));
        }
    }

    @Test
    void corruptedAndTruncatedJournalFilesAreRejected() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 2, 3);
        journal.writeIntent(recordFor(address, new byte[]{10, 20, 30}));
        Path file = journal.filePathFor(address);

        byte[] corrupted = Files.readAllBytes(file);
        corrupted[corrupted.length - 1] ^= 0x55;
        Files.write(file, corrupted);
        IOException checksumFailure = assertThrows(IOException.class, () -> journal.read(address));
        assertTrue(checksumFailure.getMessage().contains("checksum"));

        Files.write(file, new byte[]{1, 2, 3});
        assertThrows(IOException.class, () -> journal.read(address));
    }

    @Test
    void foreignUniverseIsRejectedAndUnknownChunkHasNoRecord() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        PlanetChunkAddress foreign = new PlanetChunkAddress(UUID.randomUUID(), PLANET, 0, 0);
        PlanetChunkAddress otherChunk = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 1);
        journal.writeIntent(recordFor(address, new byte[]{1}));

        assertThrows(IllegalArgumentException.class, () -> journal.filePathFor(foreign));
        assertThrows(IllegalArgumentException.class, () -> journal.writeIntent(recordFor(foreign, new byte[]{1})));
        assertTrue(journal.read(otherChunk).isEmpty());
        assertTrue(journal.read(address).isPresent());
    }

    @Test
    void scanEnumeratesRecordsAcrossPlanetsInStableOrder() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress laterPlanet = new PlanetChunkAddress(UNIVERSE, OTHER_PLANET, 0, 0);
        PlanetChunkAddress laterChunk = new PlanetChunkAddress(UNIVERSE, PLANET, 2, 0);
        PlanetChunkAddress earlierChunk = new PlanetChunkAddress(UNIVERSE, PLANET, -2, 0);
        journal.writeIntent(recordFor(laterPlanet, new byte[]{3}));
        journal.writeIntent(recordFor(laterChunk, new byte[]{2}));
        journal.writeIntent(recordFor(earlierChunk, new byte[]{1}));

        PlanetChunkSnapshotJournal.ScanResult scan = journal.scan();

        assertEquals(
                java.util.List.of(
                        recordFor(earlierChunk, new byte[]{1}),
                        recordFor(laterChunk, new byte[]{2}),
                        recordFor(laterPlanet, new byte[]{3})
                ),
                scan.records()
        );
        assertTrue(scan.issues().isEmpty());
    }

    @Test
    void scanReportsCorruptRecordWithoutHidingOtherValidRecords() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress valid = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        PlanetChunkAddress corrupt = new PlanetChunkAddress(UNIVERSE, PLANET, 1, 0);
        journal.writeIntent(recordFor(valid, new byte[]{1}));
        journal.writeIntent(recordFor(corrupt, new byte[]{2}));
        Path corruptFile = journal.filePathFor(corrupt);
        byte[] corrupted = Files.readAllBytes(corruptFile);
        corrupted[corrupted.length - 1] ^= 0x7F;
        Files.write(corruptFile, corrupted);

        PlanetChunkSnapshotJournal.ScanResult scan = journal.scan();

        assertEquals(java.util.List.of(recordFor(valid, new byte[]{1})), scan.records());
        assertEquals(1, scan.issues().size());
        assertTrue(scan.issues().get(0).reason().contains("checksum"));
    }

    @Test
    void scanIgnoresTemporaryFilesAndReportsNonCanonicalJournalNames() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress valid = new PlanetChunkAddress(UNIVERSE, PLANET, 4, 5);
        journal.writeIntent(recordFor(valid, new byte[]{1}));
        Path planetDirectory = journal.filePathFor(valid).getParent();
        Files.writeString(planetDirectory.resolve("4_5.txn.tmp"), "unfinished");
        Files.writeString(planetDirectory.resolve("bad.txn"), "invalid");

        PlanetChunkSnapshotJournal.ScanResult scan = journal.scan();

        assertEquals(java.util.List.of(recordFor(valid, new byte[]{1})), scan.records());
        assertEquals(1, scan.issues().size());
        assertTrue(scan.issues().get(0).reason().contains("filename"));
    }

    @Test
    void streamingScanEmitsValidRecordsAndCorruptIssuesIndividually() throws IOException, InterruptedException {
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress validA = new PlanetChunkAddress(UNIVERSE, PLANET, -1, 4);
        PlanetChunkAddress validB = new PlanetChunkAddress(UNIVERSE, OTHER_PLANET, 2, 3);
        PlanetChunkAddress corrupt = new PlanetChunkAddress(UNIVERSE, PLANET, 9, 9);
        journal.writeIntent(recordFor(validA, new byte[]{1}));
        journal.writeIntent(recordFor(validB, new byte[]{2}));
        journal.writeIntent(recordFor(corrupt, new byte[]{3}));
        Path corruptFile = journal.filePathFor(corrupt);
        byte[] corrupted = Files.readAllBytes(corruptFile);
        corrupted[corrupted.length - 1] ^= 0x21;
        Files.write(corruptFile, corrupted);
        java.util.List<PlanetChunkSnapshotJournal.SnapshotRecord> records = new java.util.ArrayList<>();
        java.util.List<PlanetChunkSnapshotJournal.ScanIssue> issues = new java.util.ArrayList<>();
        PlanetChunkSnapshotJournal.ScanSummary summary = journal.scanStreaming(
                new PlanetChunkSnapshotJournal.ScanListener() {
                    @Override
                    public void onRecord(PlanetChunkSnapshotJournal.SnapshotRecord record) {
                        records.add(record);
                    }
                    @Override
                    public void onIssue(PlanetChunkSnapshotJournal.ScanIssue issue) {
                        issues.add(issue);
                    }
                });
        assertEquals(2, summary.recordCount());
        assertEquals(1, summary.issueCount());
        assertEquals(2, records.size());
        assertEquals(1, issues.size());
        assertTrue(issues.get(0).reason().contains("checksum"));
    }

    @Test
    void streamingScanPropagatesConsumerInterruption() throws IOException {
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);
        journal.writeIntent(recordFor(address, new byte[]{1}));
        assertThrows(InterruptedException.class, () -> journal.scanStreaming(record -> {
            throw new InterruptedException("consumer stopped");
        }));
    }

    @Test
    void scanOfMissingJournalDirectoryIsEmpty() throws IOException {
        PlanetChunkSnapshotJournal journal =
                new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE);

        PlanetChunkSnapshotJournal.ScanResult scan = journal.scan();

        assertTrue(scan.records().isEmpty());
        assertTrue(scan.issues().isEmpty());
    }

    @Test
    void snapshotRecordRejectsInvalidTimestampLengthAndDigest() {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 0, 0);

        assertThrows(IllegalArgumentException.class, () -> new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, 0, 0, -1L, 1, "0".repeat(64)
        ));
        assertThrows(IllegalArgumentException.class, () -> new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, 0, 0, 1L, 0, "0".repeat(64)
        ));
        assertThrows(IllegalArgumentException.class, () -> new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, 0, 0, 1L, 1, "not-a-checksum"
        ));
    }

    private static PlanetChunkSnapshotJournal.SnapshotRecord recordFor(
            PlanetChunkAddress address,
            byte[] payload
    ) {
        return new PlanetChunkSnapshotJournal.SnapshotRecord(
                address,
                address.chunkX(),
                address.chunkZ(),
                123456L,
                payload.length,
                PlanetChunkSnapshotJournal.sha256Hex(payload)
        );
    }
}
