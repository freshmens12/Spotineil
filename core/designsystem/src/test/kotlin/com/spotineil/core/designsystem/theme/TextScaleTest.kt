package com.spotineil.core.designsystem.theme

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextScaleTest {
    @Test fun `sp sizes multiply by the text scale`() {
        assertEquals(22f, scaleSp(22.sp, 1f).value, 0.001f)
        assertEquals(35.2f, scaleSp(22.sp, 1.6f).value, 0.001f)
        assertEquals(30.8f, scaleSp(22.sp, 1.4f).value, 0.001f)
        assertEquals(19.36f, scaleSp(22.sp, 0.88f).value, 0.001f)
    }

    @Test fun `em sizes are left alone`() {
        assertEquals(1.2f, scaleSp(1.2.em, 1.6f).value, 0.001f)
    }

    @Test fun `unspecified stays unspecified`() {
        assertTrue(scaleSp(TextUnit.Unspecified, 1.6f) == TextUnit.Unspecified)
    }
}
