package com.vedantinvest.app

import com.vedantinvest.app.domain.ReminderSort
import com.vedantinvest.app.domain.reminderComparator
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReminderSortTest {
    private data class Item(val name: String, val date: LocalDate?, val added: Long)

    private val items = listOf(
        Item("Meera", LocalDate.of(2026, 12, 20), 3),
        Item("anil", LocalDate.of(2026, 12, 14), 1),
        Item("Zoya", null, 4),
        Item("Kiran", LocalDate.of(2026, 12, 10), 2),
    )

    private fun order(sort: ReminderSort) =
        items.sortedWith(reminderComparator(sort, { it.date }, { it.name }, { it.added })).map { it.name }

    @Test fun sortsByDeadlineNameOrAdded() {
        assertEquals(listOf("Kiran", "anil", "Meera", "Zoya"), order(ReminderSort.DeadlineSoonest))
        assertEquals(listOf("Meera", "anil", "Kiran", "Zoya"), order(ReminderSort.DeadlineLatest))
        assertEquals(listOf("anil", "Kiran", "Meera", "Zoya"), order(ReminderSort.NameAZ))
        assertEquals(listOf("Zoya", "Meera", "Kiran", "anil"), order(ReminderSort.Newest))
    }
}
