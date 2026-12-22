package dev.silverwall.nocubessky.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanetChunkSnapshotManifestReconcilerTest {
    private static final UUID UNIVERSE =
            UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID PLANET =
            UUID.fromString("20000000-0000-0000-0000-000000000001");

    @TempDir
    Path temporaryDirectory;

    @Test
    void reportsVerifiedPairAlreadyRepresentedByManifestWithoutMutation() throws IOException, InterruptedException {
        PlanetChunkAddress address = address(1, -2);
        writePair(address, new byte[]{1, 3, 5, 7});
        PlanetChunkManifest manifest = PlanetChunkManifest.empty(UNIVERSE).register(PLANET, 1, -2);
        byte[] journalBefore = Files.readAllBytes(new PlanetChunkSnapshotJournal(
                temporaryDirectory, UNIVERSE).filePathFor(address));
        byte[] payloadBefore = Files.readAllBytes(new PlanetChunkPayloadStore(
                temporaryDirectory, UNIVERSE).filePathFor(address));

        PlanetChunkSnapshotManifestReconciler.PreviewResult result =
                PlanetChunkSnapshotManifestReconciler.preview(temporaryDirectory, manifest);

        assertEquals(manifest.revision(), result.manifestRevision());
        assertEquals(1L, result.manifestEntries());
        assertEquals(1L, result.journalRecords());
        assertEquals(1L, result.verifiedPayloadPairs());
        assertEquals(1L, result.matchingManifestEntries());
        assertEquals(0L, result.snapshotsMissingFromManifest());
        assertEquals(0L, result.manifestEntriesWithoutVerifiedSnapshot());
        assertArrayEquals(journalBefore, Files.readAllBytes(new PlanetChunkSnapshotJournal(
                temporaryDirectory, UNIVERSE).filePathFor(address)));
        assertArrayEquals(payloadBefore, Files.readAllBytes(new PlanetChunkPayloadStore(
                temporaryDirectory, UNIVERSE).filePathFor(address)));
        assertTrue(manifest.contains(PLANET, 1, -2));
    }

    @Test
    void offersOnlyVerifiedSnapshotsMissingFromManifestAsAdditionCandidates()
            throws IOException, InterruptedException {
        PlanetChunkAddress address = address(4, 9);
        writePair(address, new byte[]{2, 4, 6, 8});

        PlanetChunkSnapshotManifestReconciler.PreviewResult result =
                PlanetChunkSnapshotManifestReconciler.preview(
                        temporaryDirectory, PlanetChunkManifest.empty(UNIVERSE));

        assertEquals(1L, result.verifiedPayloadPairs());
        assertEquals(0L, result.matchingManifestEntries());
        assertEquals(1L, result.snapshotsMissingFromManifest());
        assertEquals(List.of(address), result.snapshotsMissingFromManifestSample());
        assertEquals(0L, result.manifestEntriesWithoutVerifiedSnapshot());
    }

    @Test
    void reportsManifestEntriesWithoutVerifiedSnapshotsWithoutSuggestingRemoval()
            throws IOException, InterruptedException {
        PlanetChunkManifest manifest = PlanetChunkManifest.empty(UNIVERSE)
                .register(PLANET, -8, 12)
                .register(PLANET, 16, 32);

        PlanetChunkSnapshotManifestReconciler.PreviewResult result =
                PlanetChunkSnapshotManifestReconciler.preview(temporaryDirectory, manifest);

        assertEquals(2L, result.manifestEntries());
        assertEquals(0L, result.verifiedPayloadPairs());
        assertEquals(0L, result.snapshotsMissingFromManifest());
        assertEquals(2L, result.manifestEntriesWithoutVerifiedSnapshot());
        assertEquals(2, result.manifestEntriesWithoutVerifiedSnapshotSample().size());
    }

    @Test
    void excludesCorruptPayloadsFromAdditionCandidates() throws IOException, InterruptedException {
        PlanetChunkAddress address = address(11, 13);
        writePair(address, new byte[]{3, 6, 9, 12});
        Path payloadFile = new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE).filePathFor(address);
        byte[] corrupted = Files.readAllBytes(payloadFile);
        corrupted[corrupted.length - 1] ^= 0x41;
        Files.write(payloadFile, corrupted);

        PlanetChunkSnapshotManifestReconciler.PreviewResult result =
                PlanetChunkSnapshotManifestReconciler.preview(
                        temporaryDirectory, PlanetChunkManifest.empty(UNIVERSE));

        assertEquals(1L, result.journalRecords());
        assertEquals(1L, result.invalidJournalPayloadPairs());
        assertEquals(0L, result.verifiedPayloadPairs());
        assertEquals(0L, result.snapshotsMissingFromManifest());
    }

    @Test
    void capsAddressSamplesWithoutRetainingEveryMissingAddress() throws IOException, InterruptedException {
        for (int index = 0; index < 8; index++) {
            writePair(address(index, index * -2), new byte[]{(byte) (index + 1), 5, 10});
        }

        PlanetChunkSnapshotManifestReconciler.PreviewResult result =
                PlanetChunkSnapshotManifestReconciler.preview(
                        temporaryDirectory, PlanetChunkManifest.empty(UNIVERSE));

        assertEquals(8L, result.verifiedPayloadPairs());
        assertEquals(8L, result.snapshotsMissingFromManifest());
        assertEquals(PlanetChunkSnapshotManifestReconciler.MAX_SAMPLE_ADDRESSES,
                result.snapshotsMissingFromManifestSample().size());
        assertThrows(UnsupportedOperationException.class,
                () -> result.snapshotsMissingFromManifestSample().add(address(99, 99)));
    }

    @Test
    void countsMalformedJournalEntriesAsIssues() throws IOException, InterruptedException {
        Path malformed = temporaryDirectory.resolve(".snapshot-journal")
                .resolve(PLANET.toString()).resolve("not-a-chunk.txn");
        Files.createDirectories(malformed.getParent());
        Files.writeString(malformed, "malformed");

        PlanetChunkSnapshotManifestReconciler.PreviewResult result =
                PlanetChunkSnapshotManifestReconciler.preview(
                        temporaryDirectory, PlanetChunkManifest.empty(UNIVERSE));

        assertEquals(1L, result.journalIssues());
        assertEquals(0L, result.journalRecords());
    }

    private void writePair(PlanetChunkAddress address, byte[] payload) throws IOException {
        new PlanetChunkSnapshotJournal(temporaryDirectory, UNIVERSE)
                .writeIntent(new PlanetChunkSnapshotJournal.SnapshotRecord(
                        address, address.chunkX(), address.chunkZ(), 987654L,
                        payload.length, PlanetChunkSnapshotJournal.sha256Hex(payload)
                ));
        new PlanetChunkPayloadStore(temporaryDirectory, UNIVERSE)
                .save(address, address.chunkX(), address.chunkZ(), 987654L, payload);
    }

    private static PlanetChunkAddress address(int x, int z) {
        return new PlanetChunkAddress(UNIVERSE, PLANET, x, z);
    }
}
