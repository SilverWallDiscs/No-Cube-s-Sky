package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotArchiveAuditorTest {
    private static final UUID UNIVERSE =
            UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID SECOND_PLANET =
            UUID.fromString("30000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void reportsVerifiedJournalPayloadPairWithoutChangingFiles() throws IOException, InterruptedException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, -3, 8);
        byte[] payload = new byte[]{1, 4, 9, 16};
        writePair(address, payload);

        PlanetChunkSnapshotArchiveAuditor.AuditResult result =
                PlanetChunkSnapshotArchiveAuditor.audit(temporaryDirectory, UNIVERSE);

        assertEquals(1L, result.journalRecords());
        assertEquals(1L, result.verifiedPayloadPairs());
        assertEquals(0L, result.invalidPayloadPairs());
        assertEquals(1L, result.payloadFiles());
        assertEquals(0L, result.orphanPayloadFiles());
        assertEquals(0L, result.journalIssues());
        assertTrue(Files.exists(new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE)
                .filePathFor(address)));
        assertTrue(Files.exists(new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .filePathFor(address)));
    }

    @Test
    void detectsPayloadThatDoesNotMatchItsJournal() throws IOException, InterruptedException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 2, 4);
        writePair(address, new byte[]{2, 4, 6});
        Path file = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE).filePathFor(address);
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 1] ^= 0x33;
        Files.write(file, bytes);

        PlanetChunkSnapshotArchiveAuditor.AuditResult result =
                PlanetChunkSnapshotArchiveAuditor.audit(temporaryDirectory, UNIVERSE);

        assertEquals(1L, result.journalRecords());
        assertEquals(0L, result.verifiedPayloadPairs());
        assertEquals(1L, result.invalidPayloadPairs());
        assertEquals(0L, result.orphanPayloadFiles());
    }

    @Test
    void detectsOrphanPayloadWithoutJournalRecord() throws IOException, InterruptedException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, SECOND_PLANET, 10, -5);
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, 10, -5, 42L, new byte[]{3, 1, 4});

        PlanetChunkSnapshotArchiveAuditor.AuditResult result =
                PlanetChunkSnapshotArchiveAuditor.audit(temporaryDirectory, UNIVERSE);

        assertEquals(0L, result.journalRecords());
        assertEquals(1L, result.payloadFiles());
        assertEquals(1L, result.orphanPayloadFiles());
    }

    @Test
    void countsJournalRecordsWhosePayloadIsMissing() throws IOException, InterruptedException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 7, 9);
        byte[] payload = new byte[]{7, 9, 11};
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE).writeIntent(
                record(address, payload)
        );

        PlanetChunkSnapshotArchiveAuditor.AuditResult result =
                PlanetChunkSnapshotArchiveAuditor.audit(temporaryDirectory, UNIVERSE);

        assertEquals(1L, result.journalRecords());
        assertEquals(1L, result.invalidPayloadPairs());
        assertEquals(0L, result.payloadFiles());
        assertEquals(0L, result.orphanPayloadFiles());
    }

    @Test
    void countsTemporaryFilesAndMalformedPayloadPaths() throws IOException, InterruptedException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 1, 2);
        Path directory = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .filePathFor(address).getParent();
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("unfinished.ncp.123.tmp"), "partial");
        Files.writeString(directory.resolve("not-a-chunk.ncp"), "invalid");
        Files.createDirectories(temporaryDirectory.resolve("not-a-planet-uuid"));

        PlanetChunkSnapshotArchiveAuditor.AuditResult result =
                PlanetChunkSnapshotArchiveAuditor.audit(temporaryDirectory, UNIVERSE);

        assertEquals(1L, result.temporaryFiles());
        assertEquals(2L, result.malformedPayloadEntries());
    }

    @Test
    void reportsUnsafePayloadSymlinksWithoutFollowingThem() throws IOException, InterruptedException {
        PlanetChunkAddress address = new PlanetChunkAddress(UNIVERSE, PLANET, 5, 6);
        Path directory = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .filePathFor(address).getParent();
        Files.createDirectories(directory);
        Path outside = temporaryDirectory.resolve("outside.ncp");
        Files.write(outside, new byte[]{1, 2, 3});
        Path link = directory.resolve("5_6.ncp");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException | SecurityException unsupported) {
            return;
        }

        PlanetChunkSnapshotArchiveAuditor.AuditResult result =
                PlanetChunkSnapshotArchiveAuditor.audit(temporaryDirectory, UNIVERSE);

        assertEquals(1L, result.unsafeEntries());
        assertEquals(0L, result.payloadFiles());
        assertEquals(0L, result.orphanPayloadFiles());
    }

    private void writePair(PlanetChunkAddress address, byte[] payload) throws IOException {
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE).writeIntent(record(address, payload));
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, address.chunkX(), address.chunkZ(), 123456L, payload);
    }

    private static PlanetChunkSnapshotJournal.SnapshotRecord record(
            PlanetChunkAddress address, byte[] payload
    ) {
        return new PlanetChunkSnapshotJournal.SnapshotRecord(
                address, address.chunkX(), address.chunkZ(), 123456L, payload.length,
                PlanetChunkSnapshotJournal.sha256Hex(payload)
        );
    }
}
