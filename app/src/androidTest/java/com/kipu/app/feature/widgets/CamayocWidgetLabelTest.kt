package com.kipu.app.feature.widgets

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.R
import org.junit.Assert.assertEquals
import org.junit.Test

class CamayocWidgetLabelTest {
    @Test fun freeMoneyLabelDescribesTheBalance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Libre para gastar", context.getString(R.string.camayoc_widget_available))
    }
}
