package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteButtonPolicyTest {

    @Test
    fun protectedNavigationKeysCannotBeRemapped() {
        val protected = listOf(0, 3, 4, 19, 20, 21, 22, 23, 24, 25, 26, 66, 84, 160, 164, 219, 223, 224, 231)
        for (code in protected) {
            assertFalse("KeyCode $code must remain protected", RemoteButtonPolicy.isRemappableKeyCode(code))
        }
    }

    @Test
    fun tvBrandAndColorKeysAreRemappable() {
        val allowed = listOf(170, 172, 183, 184, 185, 186, 191, 192, 258, 284)
        for (code in allowed) {
            assertTrue("KeyCode $code should be remappable", RemoteButtonPolicy.isRemappableKeyCode(code))
            assertTrue(RemoteButtonPolicy.describeKeyCode(code).isNotBlank())
        }
    }

    @Test
    fun serializeAndDeserializeRoundTripFiltersProtectedKeys() {
        val input = listOf(
            RemoteButtonBinding(183, "🔴 Красная кнопка (183)", RemoteButtonPolicy.ACTION_LAUNCH_IPTV, "📺 Встроенное IPTV"),
            RemoteButtonBinding(191, "Кнопка Netflix / #4 (191)", RemoteButtonPolicy.ACTION_OPEN_LAMPA, "🎬 Открыть LAMPA"),
            RemoteButtonBinding(3, "HOME", RemoteButtonPolicy.ACTION_SLEEP_NOW, "Запрещено")
        )
        val raw = RemoteButtonPolicy.serializeBindings(input)
        val parsed = RemoteButtonPolicy.deserializeBindings(raw)

        assertEquals(2, parsed.size)
        assertEquals(183, parsed[0].keyCode)
        assertEquals(RemoteButtonPolicy.ACTION_LAUNCH_IPTV, parsed[0].actionId)
        assertEquals(191, parsed[1].keyCode)
        assertEquals(RemoteButtonPolicy.ACTION_OPEN_LAMPA, parsed[1].actionId)
    }
}
