package io.github.heynotes

import org.junit.Assert.assertEquals
import org.junit.Test

class DomainTest {
    @Test fun savesTextAfterWakePhrase() =
        assertEquals(Action.Save("buy milk"), NoteSession().onUtterance("hey notes buy milk"))

    @Test fun armsThenSaves() {
        val session = NoteSession()
        assertEquals(Action.Armed, session.onUtterance("hey notes"))
        assertEquals(Action.Save("call mom"), session.onUtterance("call mom"))
        assertEquals(Action.Ignore, session.onUtterance("random talk"))
    }

    @Test fun categorizes() = assertEquals("Shopping", RuleOrganizer().categorize("buy milk"))
}
