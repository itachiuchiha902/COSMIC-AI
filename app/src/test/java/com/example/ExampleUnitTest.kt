package com.example

import com.example.data.model.AnimationPreset
import com.example.data.model.DatabaseType
import com.example.data.model.ProviderType
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun `enum safe parsers resolve presets and providers`() {
    assertEquals(AnimationPreset.COSMIC, AnimationPreset.safeValueOf("UNKNOWN"))
    assertEquals(ProviderType.GEMINI, ProviderType.safeValueOf("GEMINI"))
    assertEquals(DatabaseType.SUPABASE, DatabaseType.safeValueOf("SUPABASE"))
  }
}
