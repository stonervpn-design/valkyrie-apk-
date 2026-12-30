package com.example.kmpios

data class ChecklistItem(
    val id: String,
    val title: String,
    val detail: String,
    val done: Boolean,
)

data class ChecklistState(
    val items: List<ChecklistItem>,
) {
    val completedCount: Int
        get() = items.count { it.done }

    val totalCount: Int
        get() = items.size

    val progressFraction: Float
        get() = if (items.isEmpty()) 0f else completedCount.toFloat() / items.size.toFloat()

    val progressPercent: Int
        get() = if (items.isEmpty()) 0 else (completedCount * 100) / items.size

    fun toggle(id: String): ChecklistState = copy(
        items = items.map { item ->
            if (item.id == id) item.copy(done = !item.done) else item
        },
    )

    fun reset(): ChecklistState = defaultChecklist()
}

// The iOS port roadmap, shown live on the device so the screen itself is the
// proof-of-pipeline: if you can read this on the iPad, the "done" rows happened.
fun defaultChecklist(): ChecklistState = ChecklistState(
    items = listOf(
        ChecklistItem(
            id = "pipeline",
            title = "Cloud-Mac build pipeline",
            detail = "GitHub Actions macOS runner builds an unsigned .ipa from Windows.",
            done = true,
        ),
        ChecklistItem(
            id = "compose-ui",
            title = "Shared Compose UI on iOS",
            detail = "Jetpack Compose rendered inside SwiftUI via ComposeUIViewController.",
            done = true,
        ),
        ChecklistItem(
            id = "sim-tests",
            title = "iOS simulator unit tests",
            detail = "Shared Kotlin tests run natively with :shared:iosSimulatorArm64Test.",
            done = true,
        ),
        ChecklistItem(
            id = "sideload",
            title = "Sideloaded onto the iPad",
            detail = "Re-signed with a free Apple ID via Sideloadly (7-day cert).",
            done = false,
        ),
        ChecklistItem(
            id = "ble",
            title = "BLE link to Flipper (CoreBluetooth)",
            detail = "iOS transport behind expect/actual; USB is Android-only.",
            done = false,
        ),
        ChecklistItem(
            id = "migrate",
            title = "Port the app into the shared module",
            detail = "~40k lines of Compose + the 46-call C crypto core via cinterop.",
            done = false,
        ),
    ),
)
