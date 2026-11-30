package com.notesis

/*
 * Curated multi-domain Template Gallery (Section E - Common).
 * Covers Construction, Development, Planning, Design, and General note
 * workflows, producing ready-to-create note blueprints with initial pages,
 * paper style, Markdown content, trade layers, Kanban/Timeline/Artboards, etc.
 */

internal enum class TemplateCategory(val label: String) {
    GENERAL("General"),
    CONSTRUCTION("Construction"),
    DEVELOPMENT("Development"),
    PLANNING("Planning"),
    DESIGN("Design"),
}

internal data class GalleryTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: TemplateCategory,
    val noteKind: NoteKind = NoteKind.INK,
    val background: PageBackground = PageBackground.BLANK,
    val initialPages: Int = 1,
    val defaultTags: List<String> = emptyList(),
    val markdownContent: String = "",
    val applyTradeLayers: Boolean = false,
    val initialKanban: Boolean = false,
    val initialTimeline: Boolean = false,
    val initialMindMapTopic: String? = null,
    val initialArtboardPreset: ArtboardPreset? = null,
    val initialArtboardCount: Int = 0,
)

internal object TemplateGallery {
    val ALL: List<GalleryTemplate> = listOf(
        // General
        GalleryTemplate(
            id = "cornell-study",
            title = "Cornell Study Sheet",
            subtitle = "Cues, notes, and bottom summary section",
            category = TemplateCategory.GENERAL,
            background = PageBackground.CORNELL,
            initialPages = 2,
            defaultTags = listOf("study"),
        ),
        GalleryTemplate(
            id = "infinite-brainstorm",
            title = "Infinite Whiteboard",
            subtitle = "Endless canvas in every direction with mind map starter",
            category = TemplateCategory.GENERAL,
            background = PageBackground.INFINITE_ALL,
            defaultTags = listOf("whiteboard"),
            initialMindMapTopic = "Central Idea",
        ),
        // Construction
        GalleryTemplate(
            id = "construction-inspection",
            title = "Site Inspection & Punch Sheet",
            subtitle = "Grid drawing sheet with all 6 construction trade layers",
            category = TemplateCategory.CONSTRUCTION,
            background = PageBackground.GRID,
            initialPages = 2,
            defaultTags = listOf("construction", "inspection"),
            applyTradeLayers = true,
        ),
        GalleryTemplate(
            id = "construction-field-log",
            title = "Daily Site Field Log (Markdown)",
            subtitle = "Weather, crew count, progress, defects & safety checks",
            category = TemplateCategory.CONSTRUCTION,
            noteKind = NoteKind.MARKDOWN,
            defaultTags = listOf("construction", "field-log"),
            markdownContent = "# Daily Site Log\n\n- Date:\n- Weather:\n- Crew count:\n\n## Trade Progress\n- Architecture:\n- Structural:\n- MEP:\n\n## Decisions & Approvals\n- [DECISION] \n\n## Safety & Punch Follow-ups\n- [ ] \n",
        ),
        // Development
        GalleryTemplate(
            id = "dev-architecture",
            title = "Architecture & ER Diagram Board",
            subtitle = "Dot canvas for system diagrams, code blocks & GitHub cards",
            category = TemplateCategory.DEVELOPMENT,
            background = PageBackground.DOT,
            initialPages = 1,
            defaultTags = listOf("dev", "architecture"),
        ),
        GalleryTemplate(
            id = "dev-rfc",
            title = "Engineering RFC / Spec (Markdown)",
            subtitle = "Context, design options, API contract, risks & decisions",
            category = TemplateCategory.DEVELOPMENT,
            noteKind = NoteKind.MARKDOWN,
            defaultTags = listOf("dev", "rfc"),
            markdownContent = "# RFC: Title\n\n## Context & Goals\n\n## Proposed Design\n```kotlin\n// Sketch API surface\n```\n\n## Trade-offs & Risks\n- [RISK] \n\n## Decisions\n- [DECISION] \n\n## Tasks\n- [ ] @owner Implement core module\n",
        ),
        // Planning
        GalleryTemplate(
            id = "planning-kanban",
            title = "Sprint Kanban Workspace",
            subtitle = "Ready-to-use 3-column Kanban board on an endless canvas",
            category = TemplateCategory.PLANNING,
            background = PageBackground.INFINITE_ALL,
            defaultTags = listOf("planning", "kanban"),
            initialKanban = true,
        ),
        GalleryTemplate(
            id = "planning-timeline",
            title = "Project Roadmap & Gantt",
            subtitle = "Milestone timeline with dependency tracking",
            category = TemplateCategory.PLANNING,
            background = PageBackground.DOT,
            defaultTags = listOf("planning", "roadmap"),
            initialTimeline = true,
        ),
        GalleryTemplate(
            id = "planning-meeting",
            title = "Meeting Minutes & Decisions",
            subtitle = "Structured agenda, decisions, and @owner action items",
            category = TemplateCategory.PLANNING,
            noteKind = NoteKind.MARKDOWN,
            defaultTags = listOf("meeting"),
            markdownContent = MeetingTemplate.WEEKLY_SYNC.markdownBody,
        ),
        // Design
        GalleryTemplate(
            id = "design-mobile-kit",
            title = "Mobile UI Frames (3 Screens)",
            subtitle = "3 side-by-side 390×844 artboards ready for SVG/Figma export",
            category = TemplateCategory.DESIGN,
            background = PageBackground.INFINITE_ALL,
            defaultTags = listOf("design", "ui"),
            initialArtboardPreset = ArtboardPreset.MOBILE,
            initialArtboardCount = 3,
        ),
        GalleryTemplate(
            id = "design-slide-deck",
            title = "Presentation Deck (4 Slides 16:9)",
            subtitle = "Ordered 16:9 artboard frames for Presentation Mode",
            category = TemplateCategory.DESIGN,
            background = PageBackground.INFINITE_ALL,
            defaultTags = listOf("design", "slides"),
            initialArtboardPreset = ArtboardPreset.SLIDE_16_9,
            initialArtboardCount = 4,
        ),
    )

    fun byCategory(category: TemplateCategory?): List<GalleryTemplate> =
        if (category == null) ALL else ALL.filter { it.category == category }

    fun find(id: String): GalleryTemplate? = ALL.firstOrNull { it.id == id }
}
