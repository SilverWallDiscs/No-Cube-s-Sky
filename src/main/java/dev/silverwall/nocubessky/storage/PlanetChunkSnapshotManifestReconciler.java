package dev.silverwall.nocubessky.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Builds a read-only, streaming preview of the differences between a logical
 * chunk manifest and the archive's verified journal/payload pairs.
 *
 * <p>The manifest is immutable and supplied by the server thread before this
 * class is submitted to the storage worker. The worker never accesses Minecraft
 * state and never changes archive files or manifest data.</p>
 */
public final class PlanetChunkSnapshotManifestReconciler {
    public static final int MAX_SAMPLE_ADDRESSES = 5;

    private PlanetChunkSnapshotManifestReconciler() {
    }

    public static PreviewResult preview(Path archiveRoot, PlanetChunkManifest manifest)
            throws IOException, InterruptedException {
        Objects.requireNonNull(archiveRoot, "archiveRoot");
        Objects.requireNonNull(manifest, "manifest");

        Path normalizedRoot = archiveRoot.toAbsolutePath().normalize();
        PlanetChunkSnapshotJournal journal = new PlanetChunkSnapshotJournal(normalizedRoot, manifest.universeId());
        PlanetChunkPayloadStore payloadStore = new PlanetChunkPayloadStore(normalizedRoot, manifest.universeId());
        MutablePreview counters = new MutablePreview();
        Set<PlanetChunkAddress> manifestAddressesWithVerifiedPayload = new HashSet<>();
        List<PlanetChunkAddress> snapshotsMissingFromManifestSample = new ArrayList<>();

        journal.scanStreaming(new PlanetChunkSnapshotJournal.ScanListener() {
            @Override
            public void onRecord(PlanetChunkSnapshotJournal.SnapshotRecord record)
                    throws InterruptedException {
                checkInterrupted();
                counters.journalRecords++;
                try {
                    SnapshotPayloadVerifier.verify(payloadStore, record);
                    counters.verifiedPayloadPairs++;
                    if (manifest.chunks().contains(record.address())) {
                        if (manifestAddressesWithVerifiedPayload.add(record.address())) {
                            counters.matchingManifestEntries++;
                        }
                    } else {
                        counters.snapshotsMissingFromManifest++;
                        if (snapshotsMissingFromManifestSample.size() < MAX_SAMPLE_ADDRESSES) {
                            snapshotsMissingFromManifestSample.add(record.address());
                        }
                    }
                } catch (IOException | RuntimeException invalidPayload) {
                    counters.invalidJournalPayloadPairs++;
                }
            }

            @Override
            public void onIssue(PlanetChunkSnapshotJournal.ScanIssue issue)
                    throws InterruptedException {
                checkInterrupted();
                counters.journalIssues++;
            }
        });

        List<PlanetChunkAddress> manifestEntriesWithoutVerifiedSnapshotSample = new ArrayList<>();
        for (PlanetChunkAddress address : manifest.chunks()) {
            checkInterrupted();
            if (!manifestAddressesWithVerifiedPayload.contains(address)) {
                counters.manifestEntriesWithoutVerifiedSnapshot++;
                if (manifestEntriesWithoutVerifiedSnapshotSample.size() < MAX_SAMPLE_ADDRESSES) {
                    manifestEntriesWithoutVerifiedSnapshotSample.add(address);
                }
            }
        }

        return new PreviewResult(
                manifest.revision(),
                manifest.chunks().size(),
                counters.journalRecords,
                counters.journalIssues,
                counters.verifiedPayloadPairs,
                counters.invalidJournalPayloadPairs,
                counters.matchingManifestEntries,
                counters.snapshotsMissingFromManifest,
                counters.manifestEntriesWithoutVerifiedSnapshot,
                snapshotsMissingFromManifestSample,
                manifestEntriesWithoutVerifiedSnapshotSample
        );
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Snapshot manifest preview was cancelled.");
        }
    }

    private static final class MutablePreview {
        private long journalRecords;
        private long journalIssues;
        private long verifiedPayloadPairs;
        private long invalidJournalPayloadPairs;
        private long matchingManifestEntries;
        private long snapshotsMissingFromManifest;
        private long manifestEntriesWithoutVerifiedSnapshot;
    }

    public record PreviewResult(
            long manifestRevision,
            long manifestEntries,
            long journalRecords,
            long journalIssues,
            long verifiedPayloadPairs,
            long invalidJournalPayloadPairs,
            long matchingManifestEntries,
            long snapshotsMissingFromManifest,
            long manifestEntriesWithoutVerifiedSnapshot,
            List<PlanetChunkAddress> snapshotsMissingFromManifestSample,
            List<PlanetChunkAddress> manifestEntriesWithoutVerifiedSnapshotSample
    ) {
        public PreviewResult {
            Objects.requireNonNull(snapshotsMissingFromManifestSample, "snapshotsMissingFromManifestSample");
            Objects.requireNonNull(manifestEntriesWithoutVerifiedSnapshotSample,
                    "manifestEntriesWithoutVerifiedSnapshotSample");
            snapshotsMissingFromManifestSample = List.copyOf(snapshotsMissingFromManifestSample);
            manifestEntriesWithoutVerifiedSnapshotSample =
                    List.copyOf(manifestEntriesWithoutVerifiedSnapshotSample);
            if (manifestRevision < 0L || manifestEntries < 0L || journalRecords < 0L || journalIssues < 0L
                    || verifiedPayloadPairs < 0L || invalidJournalPayloadPairs < 0L
                    || matchingManifestEntries < 0L || snapshotsMissingFromManifest < 0L
                    || manifestEntriesWithoutVerifiedSnapshot < 0L
                    || verifiedPayloadPairs + invalidJournalPayloadPairs != journalRecords
                    || matchingManifestEntries + snapshotsMissingFromManifest != verifiedPayloadPairs
                    || matchingManifestEntries + manifestEntriesWithoutVerifiedSnapshot != manifestEntries
                    || snapshotsMissingFromManifestSample.size() > MAX_SAMPLE_ADDRESSES
                    || snapshotsMissingFromManifestSample.size() > snapshotsMissingFromManifest
                    || manifestEntriesWithoutVerifiedSnapshotSample.size() > MAX_SAMPLE_ADDRESSES
                    || manifestEntriesWithoutVerifiedSnapshotSample.size() > manifestEntriesWithoutVerifiedSnapshot) {
                throw new IllegalArgumentException("Snapshot manifest preview counters are invalid.");
            }
        }
    }
}
