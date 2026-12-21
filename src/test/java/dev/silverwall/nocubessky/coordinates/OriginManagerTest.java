package dev.silverwall.nocubessky.coordinates;

import dev.silverwall.nocubessky.universe.UniversePosition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OriginManagerTest {
    private static final CoordinateTransform INITIAL_TRANSFORM = new CoordinateTransform(
            new UniversePosition(2.0, 0.5, -4.0),
            LocalSpacePosition.ZERO,
            CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
    );

    @Test
    void positionsWithinTheThresholdDoNotRequestRecentering() {
        OriginManager manager = OriginManager.createDefault(INITIAL_TRANSFORM);
        LocalSpacePosition local = new LocalSpacePosition(16_384.0, -128.0, 64.0);

        assertFalse(manager.shouldRecenter(local));
        assertTrue(manager.previewRecenter(local).isEmpty());
        assertEquals(0L, manager.recenterCount());
    }

    @Test
    void previewAndApplyKeepTheReferenceAtTheSameUniversePosition() {
        OriginManager manager = OriginManager.createDefault(INITIAL_TRANSFORM);
        LocalSpacePosition before = new LocalSpacePosition(20_001.5, 128.0, -17_601.25);
        UniversePosition universalBefore = INITIAL_TRANSFORM.toUniverse(before);

        OriginManager.RecenterPlan plan = manager.previewRecenter(before).orElseThrow();
        OriginManager updated = manager.apply(plan);
        UniversePosition universalAfter = updated.transform().toUniverse(plan.referenceAfter());

        assertTrue(manager.shouldRecenter(before));
        assertEquals(universalBefore.xLightYears(), universalAfter.xLightYears(), 1.0e-12);
        assertEquals(universalBefore.yLightYears(), universalAfter.yLightYears(), 1.0e-12);
        assertEquals(universalBefore.zLightYears(), universalAfter.zLightYears(), 1.0e-12);
        assertTrue(plan.referenceAfter().maximumAbsoluteComponent()
                <= OriginManager.DEFAULT_ALIGNMENT_GRID_BLOCKS / 2.0);
        assertEquals(1L, updated.recenterCount());
        assertFalse(updated.shouldRecenter(plan.referenceAfter()));
    }

    @Test
    void localShiftIsAlignedToTheConfiguredGrid() {
        OriginManager manager = OriginManager.createDefault(INITIAL_TRANSFORM);
        OriginManager.RecenterPlan plan = manager.previewRecenter(
                new LocalSpacePosition(19_000.0, -32_001.0, 100.0)
        ).orElseThrow();

        double grid = manager.alignmentGridBlocks();
        assertEquals(0.0, Math.abs(plan.localShift().x() % grid), 1.0e-9);
        assertEquals(0.0, Math.abs(plan.localShift().y() % grid), 1.0e-9);
        assertEquals(0.0, Math.abs(plan.localShift().z() % grid), 1.0e-9);
    }

    @Test
    void repeatedRecentersKeepTheLogicalPositionStable() {
        OriginManager manager = OriginManager.createDefault(INITIAL_TRANSFORM);
        LocalSpacePosition current = new LocalSpacePosition(25_000.0, 0.0, 0.0);

        for (int step = 0; step < 3; step++) {
            UniversePosition before = manager.transform().toUniverse(current);
            OriginManager.RecenterPlan plan = manager.previewRecenter(current).orElseThrow();
            manager = manager.apply(plan);
            UniversePosition after = manager.transform().toUniverse(plan.referenceAfter());

            assertEquals(before.xLightYears(), after.xLightYears(), 1.0e-12);
            assertEquals(before.yLightYears(), after.yLightYears(), 1.0e-12);
            assertEquals(before.zLightYears(), after.zLightYears(), 1.0e-12);
            current = plan.referenceAfter().add(new LocalSpacePosition(25_000.0, 0.0, 0.0));
        }

        assertEquals(3L, manager.recenterCount());
    }

    @Test
    void stalePlansCannotBeAppliedToAnotherOriginState() {
        OriginManager first = OriginManager.createDefault(INITIAL_TRANSFORM);
        OriginManager other = OriginManager.createDefault(new CoordinateTransform(
                new UniversePosition(5.0, 0.5, -4.0),
                LocalSpacePosition.ZERO,
                CoordinateTransform.DEFAULT_BLOCKS_PER_LIGHT_YEAR
        ));
        OriginManager.RecenterPlan plan = first.previewRecenter(
                new LocalSpacePosition(20_000.0, 0.0, 0.0)
        ).orElseThrow();

        assertThrows(IllegalArgumentException.class, () -> other.apply(plan));
    }

    @Test
    void invalidThresholdAndGridValuesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new OriginManager(
                INITIAL_TRANSFORM, 0.0, 1_024.0
        ));
        assertThrows(IllegalArgumentException.class, () -> new OriginManager(
                INITIAL_TRANSFORM, 16_384.0, Double.NaN
        ));
    }
}
