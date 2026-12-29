package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class PhotoRegionTest {
    @Test fun cropBoundsUsePreviewDimensionsAndStayInsideImage() {
        assertEquals(PhotoBounds(0, 0, 1024, 768), PhotoRegion().bounds(1024, 768))
        assertEquals(PhotoBounds(25, 50, 75, 150),
            PhotoRegion(.25f, .25f, .75f, .75f).bounds(100, 200))
        assertEquals(PhotoBounds(0, 0, 1, 1),
            PhotoRegion(.1f, .1f, .9f, .9f).bounds(1, 1))
    }

    @Test fun sliderCannotCollapseOrMoveOutsideOriginal() {
        val narrow = PhotoRegion().horizontal(.9f, .91f).vertical(1f, 1f)
        assertTrue(narrow.right - narrow.left >= .049f)
        assertTrue(narrow.bottom - narrow.top >= .049f)
        assertEquals(1f, narrow.bottom, 0f)
        assertThrows(IllegalArgumentException::class.java) { PhotoRegion(right = 0f) }
        assertThrows(IllegalArgumentException::class.java) { PhotoRegion(left = Float.NaN) }
        assertThrows(IllegalArgumentException::class.java) { PhotoRegion().bounds(2049, 1) }
    }
}
