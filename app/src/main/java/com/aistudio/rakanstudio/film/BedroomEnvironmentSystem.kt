package com.aistudio.rakanstudio.film

/**
 * Defines the complete giant bedroom environment in exact CENTIMETERS (400 x 500 x 280 cm).
 * Furniture, woven rug, bed legs, duvet folds, wardrobe, desk, chair, window, curtains, lamps,
 * and giant household cover props (books, pencils, mugs, papers, charger bricks, coiled cables).
 */
class BedroomEnvironmentSystem {

    // Giant Rug centered in the lower middle battlefield area (240 x 200 cm, 0.7 cm thick)
    val rugMinX = -115f
    val rugMaxX = 125f
    val rugMinZ = -105f
    val rugMaxZ = 95f
    val rugThickness = 0.7f

    // Giant Wooden Bed on the left/back side (195 x 220 cm, mattress clearance = 38 cm so soldiers fight underneath!)
    val bedMinX = -196f
    val bedMaxX = -1f
    val bedMinZ = -242f
    val bedMaxZ = -22f
    val bedUnderClearance = 38f
    val bedMattressTop = 74f

    // Solid furniture and cover props (used for both visuals and collision/grounding)
    val solidObstacles: List<AabbObstacle> = listOf(
        // Bed 4 thick wooden legs (soldiers weave & take cover between them!)
        AabbObstacle("bed_leg_fl", -191f, -179f, -39f, -27f, 40f),
        AabbObstacle("bed_leg_fr", -18f, -6f, -39f, -27f, 40f),
        AabbObstacle("bed_leg_bl", -191f, -179f, -237f, -225f, 40f),
        AabbObstacle("bed_leg_br", -18f, -6f, -237f, -225f, 40f),

        // Giant Wardrobe on back-right wall
        AabbObstacle("wardrobe", 76f, 196f, -244f, -178f, 224f),

        // Giant Desk & Chair on front-left side
        AabbObstacle("desk_leg_fl", -190f, -182f, 188f, 196f, 74f),
        AabbObstacle("desk_leg_fr", -58f, -50f, 188f, 196f, 74f),
        AabbObstacle("desk_leg_bl", -190f, -182f, 118f, 126f, 74f),
        AabbObstacle("desk_leg_br", -58f, -50f, 118f, 126f, 74f),
        AabbObstacle("chair_base", -96f, -44f, 200f, 246f, 46f),

        // Tactical Floor Cover Props (huge compared to 10cm soldiers!)
        AabbObstacle("book_stack_red", -48f, -18f, 24f, 52f, 11.5f),
        AabbObstacle("book_stack_blue", 44f, 76f, -18f, 14f, 9.5f),
        AabbObstacle("book_center_open", -10f, 22f, 58f, 80f, 4.2f),
        AabbObstacle("charger_brick", 20f, 33f, 28f, 42f, 6.8f),
        AabbObstacle("coffee_mug", -76f, -58f, 64f, 82f, 14.5f),
        AabbObstacle("mug_desk_drop", 68f, 84f, 70f, 86f, 13.5f),
        AabbObstacle("shoebox_cover", 118f, 162f, 38f, 98f, 16f),
    )

    // Pre-built architectural & household prop list for fast zero-GC rendering
    val propBoxes: List<EnvBox> = listOf(
        // === Giant Books (cover forts!) ===
        EnvBox("book_r1", -33f, 0.7f, 38f, 30f, 4.2f, 24f, 0x5B2C2E, rotYDeg = 12f, spec = 0.16f, shakeFactor = 0.2f, isBook = true),
        EnvBox("book_r2", -32f, 4.9f, 37f, 27f, 3.6f, 21f, 0x2F4858, rotYDeg = -6f, spec = 0.18f, shakeFactor = 0.35f, isBook = true),
        EnvBox("book_r3", -34f, 8.5f, 39f, 22f, 3.0f, 18f, 0x8F6B3D, rotYDeg = 18f, spec = 0.15f, shakeFactor = 0.5f, isBook = true),

        EnvBox("book_b1", 60f, 0.7f, -2f, 32f, 4.4f, 26f, 0x1D3557, rotYDeg = -14f, spec = 0.16f, shakeFactor = 0.2f, isBook = true),
        EnvBox("book_b2", 59f, 5.1f, -3f, 28f, 3.8f, 22f, 0x457B9D, rotYDeg = 8f, spec = 0.18f, shakeFactor = 0.4f, isBook = true),

        EnvBox("book_open_l", 1f, 0.7f, 69f, 18f, 2.2f, 22f, 0xE7E1D3, rotYDeg = -4f, spec = 0.08f, shakeFactor = 0.6f),
        EnvBox("book_open_r", 15f, 0.7f, 70f, 18f, 2.2f, 22f, 0xDDD5C2, rotYDeg = 6f, spec = 0.08f, shakeFactor = 0.6f),
        EnvBox("book_open_spine", 8f, 0.7f, 69.5f, 2.5f, 2.5f, 23f, 0x3D2E25, rotYDeg = 1f, spec = 0.12f, shakeFactor = 0.4f),

        // Extra books under bed & near desk
        EnvBox("book_ub1", -95f, 0f, -95f, 28f, 4.0f, 22f, 0x3A5A40, rotYDeg = 22f, spec = 0.15f, shakeFactor = 0.25f, isBook = true),
        EnvBox("book_ub2", -125f, 0f, -52f, 26f, 3.6f, 20f, 0x6D4C41, rotYDeg = -28f, spec = 0.14f, shakeFactor = 0.3f, isBook = true),
        EnvBox("book_desk_1", -138f, 76f, 146f, 30f, 4.2f, 22f, 0x7A2021, rotYDeg = 10f, spec = 0.18f, isBook = true),
        EnvBox("book_desk_2", -136f, 80.2f, 147f, 25f, 3.2f, 19f, 0x264653, rotYDeg = -14f, spec = 0.18f, isBook = true),
        EnvBox("book_desk_3", -90f, 76f, 138f, 28f, 2.6f, 36f, 0xE5DEC9, rotYDeg = 4f, spec = 0.08f),

        // === USB Charger Bricks & Adapter Blocks ===
        EnvBox("charger_1", 26.5f, 0.7f, 35f, 11.5f, 6.4f, 13.5f, 0xE6E8EC, rotYDeg = 16f, spec = 0.42f, shakeFactor = 0.65f),
        EnvBox("charger_plug", 28f, 7.1f, 35f, 3.0f, 1.8f, 2.6f, 0x9CA3AF, rotYDeg = 16f, spec = 0.75f, shakeFactor = 0.65f),
        EnvBox("charger_2", -110f, 0f, 112f, 12f, 5.5f, 9f, 0x1E222B, rotYDeg = -22f, spec = 0.38f, shakeFactor = 0.4f),

        // === Shoebox / Storage Fort ===
        EnvBox("shoebox_body", 140f, 0f, 68f, 44f, 15f, 58f, 0xB78E65, rotYDeg = -8f, spec = 0.10f, shakeFactor = 0.25f),
        EnvBox("shoebox_lid", 140f, 14.5f, 68f, 45.6f, 3.2f, 59.6f, 0x9B744E, rotYDeg = -6f, spec = 0.12f, shakeFactor = 0.35f),

        // === Giant Scattered Papers / Notes on Rug & Desk ===
        EnvBox("paper_1", -12f, 0.78f, -12f, 21f, 0.18f, 29f, 0xEAE4D3, rotYDeg = 18f, spec = 0.05f, shakeFactor = 0.9f),
        EnvBox("paper_2", 26f, 0.78f, -34f, 21f, 0.18f, 29f, 0xE5DEC9, rotYDeg = -24f, spec = 0.05f, shakeFactor = 0.9f),
        EnvBox("paper_3", -56f, 0.78f, 10f, 20f, 0.18f, 26f, 0xF0EADC, rotYDeg = 35f, spec = 0.05f, shakeFactor = 0.9f),
        EnvBox("paper_4", 82f, 0.78f, 28f, 21f, 0.18f, 29f, 0xE9E3D2, rotYDeg = -12f, spec = 0.05f, shakeFactor = 0.9f),
        EnvBox("paper_5", -108f, 0.08f, 134f, 21f, 0.18f, 29f, 0xECE6D6, rotYDeg = 41f, spec = 0.05f, shakeFactor = 0.8f),

        // === Bedside Nightstand ===
        EnvBox("nightstand", 24f, 0f, -206f, 44f, 56f, 42f, 0x5B3B28, spec = 0.24f),
        EnvBox("nightstand_drawer", 24f, 34f, -184f, 38f, 14f, 2f, 0x4A2E1E, spec = 0.22f),
        EnvBox("alarm_clock", 32f, 56f, -206f, 12f, 7f, 6f, 0x1F242E, spec = 0.55f, emissive = 0.2f),

        // === Small Tactical Storage Crates / Tissues Box ===
        EnvBox("tissue_box", -155f, 76f, 126f, 24f, 12f, 13f, 0x4A6B82, rotYDeg = 8f, spec = 0.14f),
    )

    // Giant pencils resting on the floor & desk (cylinders oriented horizontally)
    data class PencilProp(val x: Float, val y: Float, val z: Float, val length: Float, val radius: Float, val yawDeg: Float, val bodyRgb: Int)
    val pencils: List<PencilProp> = listOf(
        PencilProp(-2f, 1.3f, 14f, 32f, 1.1f, 28f, 0xE8B931),
        PencilProp(42f, 1.3f, 42f, 30f, 1.1f, -34f, 0xD1495B),
        PencilProp(-56f, 1.3f, -28f, 34f, 1.1f, 64f, 0x2E86AB),
        PencilProp(-88f, 77.1f, 165f, 28f, 1.0f, -18f, 0xE8B931),
        PencilProp(-112f, 77.1f, 160f, 26f, 1.0f, 40f, 0x2A9D8F),
    )

    // Giant ceramic mugs
    data class MugProp(val x: Float, val y: Float, val z: Float, val radius: Float, val height: Float, val colorRgb: Int, val shakeFactor: Float)
    val mugs: List<MugProp> = listOf(
        MugProp(-67f, 0.7f, 73f, 8.2f, 14.5f, 0xEFECE6, 0.5f),
        MugProp(76f, 0.7f, 78f, 7.6f, 13.5f, 0x355C7D, 0.45f),
        MugProp(-128f, 76f, 174f, 7.2f, 13.0f, 0xB85D43, 0.1f),
    )

    // Coiled charging cables snaking across the rug as miniature trenches
    data class CableSegment(val x0: Float, val z0: Float, val x1: Float, val z1: Float, val radius: Float, val colorRgb: Int)
    val cables: List<CableSegment> = listOf(
        CableSegment(26f, 35f, 52f, 26f, 0.9f, 0x1A1E24),
        CableSegment(52f, 26f, 78f, 16f, 0.9f, 0x1A1E24),
        CableSegment(78f, 16f, 108f, -10f, 0.9f, 0x1A1E24),
        CableSegment(26f, 35f, -4f, 42f, 0.85f, 0xE5E7EB),
        CableSegment(-4f, 42f, -26f, 26f, 0.85f, 0xE5E7EB),
        CableSegment(-26f, 26f, -68f, -6f, 0.85f, 0xE5E7EB),
        CableSegment(-68f, -6f, -110f, -28f, 0.85f, 0xE5E7EB),
    )
}
