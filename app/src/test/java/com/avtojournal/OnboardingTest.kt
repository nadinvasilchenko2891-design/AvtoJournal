package com.avtojournal

import com.avtojournal.data.Onboarding
import com.avtojournal.data.Onboarding.Answer
import com.avtojournal.data.Onboarding.Fuel
import com.avtojournal.data.Onboarding.Gearbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest {
    private val now = 1_800_000_000_000L

    @Test fun vehicleFromAnswers() {
        val v = Onboarding.vehicle("Skoda", "Octavia", 2013, 196_000, Fuel.LPG)
        assertEquals("Skoda", v.brand); assertEquals("Octavia", v.model); assertEquals("Skoda Octavia", v.name)
        assertEquals("Бензин", v.fuelType); assertTrue(v.isBiFuel); assertEquals(196_000, v.initialOdometer)
        assertEquals("Моя машина", Onboarding.vehicle(" ", "", null, 1, Fuel.PETROL).name)
    }

    @Test fun itemsByFuelAndGearbox() {
        val d = Onboarding.vehicle("Volkswagen", "Golf", null, 1, Fuel.DIESEL)
        val di = Onboarding.items(d, Fuel.DIESEL, Gearbox.AUTO).map { it.title }
        assertTrue("Масло в АКПП" in di); assertTrue("Свечи зажигания" !in di)
        val e = Onboarding.vehicle("Nissan", "Leaf", null, 1, Fuel.ELECTRIC)
        val ei = Onboarding.items(e, Fuel.ELECTRIC, Gearbox.AUTO).map { it.title }
        assertTrue(ei.none { it.contains("масло", true) || it.contains("масла", true) || it.contains("ГРМ") })
        assertTrue("Тормозная жидкость" in ei)
    }

    @Test fun answersBecomeLastDone() {
        val v = Onboarding.vehicle("Volkswagen", "Golf", null, 100_000, Fuel.PETROL)
        val oil = Onboarding.items(v, Fuel.PETROL, Gearbox.MANUAL).first { it.title.startsWith("Замена масла") }
        val r = Onboarding.apply(oil, Answer.RECENT, 100_000, now)
        assertEquals(100_000, r.lastDoneOdometer); assertEquals(now, r.lastDoneDate); assertEquals("", r.notes)
        val u = Onboarding.apply(oil, Answer.UNKNOWN, 100_000, now)
        assertEquals(90_000, u.lastDoneOdometer); assertTrue(u.lastDoneDate!! < now); assertEquals(Onboarding.NOTE_UNKNOWN, u.notes)
        val fluid = Onboarding.items(v, Fuel.PETROL, Gearbox.MANUAL).first { it.title == "Тормозная жидкость" }
        assertNull(Onboarding.apply(fluid, Answer.LONG, 100_000, now).lastDoneOdometer)
    }
}
