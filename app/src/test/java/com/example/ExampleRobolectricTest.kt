package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `toolForge json round-trip preserves definition`() {
    val original = com.example.data.model.CustomToolDefinition(
      id = "tool_ci_rt",
      name = "Interés Compuesto",
      description = "Calcula el monto final con capitalización anual.",
      kind = com.example.data.model.CustomToolKind.CALCULATOR,
      triggerKeywords = listOf("interes compuesto", "capitalizacion"),
      inputs = listOf(
        com.example.data.model.CustomToolInputField("capital", "Capital", "NUMBER", "1000", "EUR"),
        com.example.data.model.CustomToolInputField("tasa_anual", "Tasa anual", "NUMBER", "5", "%"),
        com.example.data.model.CustomToolInputField("anios", "Años", "NUMBER", "3", "años")
      ),
      formulaOrRules = "round(capital * pow(1 + tasa_anual / 100, anios), 2)",
      outputTemplate = "Monto final: {{result}}",
      checklistItems = emptyList(),
      engineUsed = "ToolForge",
      usageCount = 2,
      createdAtMs = 1700000000000L
    )
    val json = com.example.domain.tools.ToolForgeEngine.toJson(original)
    val restored = com.example.domain.tools.ToolForgeEngine.fromJson(json)
    org.junit.Assert.assertEquals(original, restored)
  }
}
