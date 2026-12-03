package org.bars4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;

import org.bars4j.render.RenderSpec;
import org.junit.jupiter.api.Test;

/**
 * RenderSpec.builder()/toBuilder() (item 6 of the 2.2.0 plan): the builder produces a spec equal
 * to the equivalent canonical constructor call, out-of-bounds values fail with the same messages,
 * and toBuilder().build() reproduces the original.
 */
class RenderSpecBuilderTest {

    @Test
    void builderProducesTheEquivalentSpec() {
        RenderSpec built = RenderSpec.builder()
                .barWidth(2).barHeight(80).wideRatio(3.0)
                .moduleSize(6)
                .foreground(Color.BLACK).background(Color.WHITE)
                .quietZone(10).fontSize(14)
                .build();
        RenderSpec canonical = new RenderSpec(2, 80, 3.0, 6, Color.BLACK, Color.WHITE, 10, 14);
        assertEquals(canonical, built);
    }

    @Test
    void unsetFieldsKeepTheDefaults() {
        assertEquals(new RenderSpec(0, 0, 0.0, 0, Color.BLACK, Color.WHITE, 10, 14),
                RenderSpec.builder().build());
        assertEquals(RenderSpec.linearDefaults(), RenderSpec.builder().build());
        assertEquals(RenderSpec.matrixDefaults(), RenderSpec.builder().build());
    }

    @Test
    void nullColorsAreStoredVerbatimLikeTheCanonicalConstructor() {
        // The canonical constructor stores null verbatim (the renderers normalize to black on
        // white); the builder must behave identically.
        assertEquals(new RenderSpec(0, 0, 0.0, 0, null, null, 10, 14),
                RenderSpec.builder().foreground(null).background(null).build());
    }

    @Test
    void toBuilderReproducesTheOriginal() {
        RenderSpec original = new RenderSpec(3, 90, 2.5, 8, Color.RED, Color.BLUE, 4, 20);
        assertEquals(original, original.toBuilder().build());
        // Deriving changes only the named field:
        assertEquals(new RenderSpec(5, 90, 2.5, 8, Color.RED, Color.BLUE, 4, 20),
                original.toBuilder().barWidth(5).build());
    }

    @Test
    void outOfBoundsValuesFailWithTheSameMessages() {
        // same message as the canonical constructor:
        IllegalArgumentException viaBuilder = assertThrows(IllegalArgumentException.class,
                () -> RenderSpec.builder().barWidth(101).build());
        IllegalArgumentException viaCanonical = assertThrows(IllegalArgumentException.class,
                () -> new RenderSpec(101, 0, 0.0, 0, Color.BLACK, Color.WHITE, 10, 14));
        assertEquals(viaCanonical.getMessage(), viaBuilder.getMessage());

        assertEquals(assertThrows(IllegalArgumentException.class,
                        () -> RenderSpec.builder().quietZone(-1).build()).getMessage(),
                assertThrows(IllegalArgumentException.class,
                        () -> new RenderSpec(0, 0, 0.0, 0, Color.BLACK, Color.WHITE, -1, 14)).getMessage());

        assertEquals(assertThrows(IllegalArgumentException.class,
                        () -> RenderSpec.builder().fontSize(0).build()).getMessage(),
                assertThrows(IllegalArgumentException.class,
                        () -> new RenderSpec(0, 0, 0.0, 0, Color.BLACK, Color.WHITE, 10, 0)).getMessage());

        assertEquals(assertThrows(IllegalArgumentException.class,
                        () -> RenderSpec.builder().wideRatio(0.5).build()).getMessage(),
                assertThrows(IllegalArgumentException.class,
                        () -> new RenderSpec(0, 0, 0.5, 0, Color.BLACK, Color.WHITE, 10, 14)).getMessage());
    }
}
