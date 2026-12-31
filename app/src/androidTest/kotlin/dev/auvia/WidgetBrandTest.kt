package dev.auvia

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.widget.ImageView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class WidgetBrandTest {
    private fun pixels(drawable: Drawable): Bitmap =
        Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888).also { bitmap ->
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
        }

    @Test fun everyWidgetSizeUsesIdenticalLauncherArtwork() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        instrumentation.runOnMainSync {
            val expected = pixels(requireNotNull(app.getDrawable(R.drawable.brand_foreground)))
            val variants = listOf(
                R.layout.auvia_widget_slim to R.id.widget_ask,
                R.layout.auvia_widget to R.id.widget_ask,
                R.layout.auvia_widget_medium to R.id.widget_ask,
                R.layout.auvia_widget_large to R.id.widget_brand
            )
            variants.forEach { (layout, id) ->
                val root = LayoutInflater.from(app).inflate(layout, null)
                val image = requireNotNull(root.findViewById<ImageView>(id))
                val actual = pixels(requireNotNull(image.drawable))
                try {
                    assertTrue("Widget layout $layout differs from shared brand", expected.sameAs(actual))
                } finally {
                    actual.recycle()
                }
            }
            expected.recycle()
        }
    }
}
