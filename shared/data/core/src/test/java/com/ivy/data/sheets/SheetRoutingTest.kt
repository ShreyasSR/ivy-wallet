package com.ivy.data.sheets

import io.kotest.matchers.shouldBe
import org.junit.Test

class SheetRoutingTest {
    private fun route(
        title: String,
        transfer: Boolean = true,
        grocery: Boolean = false,
        description: String = ""
    ) = SheetRouting.route(title, description, transfer, grocery)

    @Test
    fun `transfers mentioning Raghu`() {
        route("Raghu - meds") shouldBe Destination.Raghu
        route("Meds", description = "for raghu") shouldBe Destination.Raghu
        route("Raghunandan") shouldBe null
        route("Raghu - meds", transfer = false) shouldBe null
    }

    @Test
    fun `transfers of Appa or Amma need a sub category in brackets`() {
        route("Appa - train (Travel)") shouldBe Destination.Travel("Appa", "Travel")
        route("Amma & Appa (Temple)") shouldBe Destination.Travel("Appa & Amma", "Temple")
        route("Appa - train") shouldBe null
        route("Appa - veggies (77)") shouldBe null
        route("Appam (Temple)") shouldBe null
        route("Appa (Temple)", transfer = false) shouldBe null
    }

    @Test
    fun `everything else is decided by the category`() {
        route("Amazon Now - Appa", grocery = true) shouldBe Destination.Grocery
        route("Milk", transfer = false, grocery = true) shouldBe Destination.Grocery
        route("Milk") shouldBe null
    }
}
