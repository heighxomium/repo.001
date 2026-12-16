package com.mlbb.plus.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.R
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.KnowledgeActionTarget
import com.mlbb.plus.ui.model.KnowledgeBaseData
import com.mlbb.plus.ui.model.KnowledgeTable
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes
import com.mlbb.plus.ui.theme.AppTheme
import kotlinx.coroutines.launch

@Composable
fun KnowledgeBaseScreen(
    onBack: () -> Unit,
    onNavigate: (KnowledgeActionTarget) -> Unit
) {
    val entries = KnowledgeBaseData.entries
    var selectedId by rememberSaveable { mutableStateOf(entries.first().id) }
    var mobileReading by rememberSaveable { mutableStateOf(false) }
    val readerScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    val activeIndex = entries.indexOfFirst { it.id == selectedId }.let { if (it >= 0) it else 0 }
    val activeEntry = entries[activeIndex]
    val prevEntry = if (activeIndex > 0) entries[activeIndex - 1] else null
    val nextEntry = if (activeIndex < entries.lastIndex) entries[activeIndex + 1] else null

    fun selectTopic(id: String) {
        selectedId = id
        mobileReading = true
        scope.launch { readerScroll.scrollTo(0) }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        val isWide = maxWidth >= 840.dp

        BackHandler(enabled = !isWide && mobileReading) {
            mobileReading = false
        }

        Column(Modifier.fillMaxSize()) {
            AppTopBar(
                title = if (!isWide && mobileReading) activeEntry.title else "Knowledge Base",
                subtitle = if (!isWide && mobileReading) "Tap Back for all topics"
                else "${entries.size} reference guides for MLBB mechanics",
                onBack = {
                    if (!isWide && mobileReading) {
                        mobileReading = false
                    } else {
                        onBack()
                    }
                }
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isWide || !mobileReading) {
                    Column(
                        modifier = (if (isWide) Modifier.width(340.dp) else Modifier.fillMaxWidth())
                            .fillMaxHeight()
                            .then(
                                if (isWide) {
                                    Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                } else {
                                    Modifier
                                }
                            )
                            .screenBackground()
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(AppDimens.Space12),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                        ) {
                            entries.forEach { entry ->
                                val selected = entry.id == activeEntry.id
                                AppCard(
                                    onClick = { selectTopic(entry.id) },
                                    containerColor = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else MaterialTheme.colorScheme.surfaceContainer,
                                    borderColor = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    contentPadding = PaddingValues(AppDimens.Space12),
                                    modifier = Modifier.testTag("kb_topic_${entry.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)
                                        ) {
                                            Text(
                                                text = entry.categoryLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = entry.summary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        AppIcon(
                                            icon = AppIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            size = AppDimens.IconSizeSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isWide || mobileReading) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(readerScroll)
                            .padding(horizontal = AppDimens.Space20, vertical = AppDimens.Space16),
                        verticalArrangement = Arrangement.spacedBy(AppDimens.Space16)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                            Text(
                                text = stringResource(
                                    R.string.kb_topic_progress,
                                    activeEntry.categoryLabel,
                                    activeIndex + 1,
                                    entries.size
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = activeEntry.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = activeEntry.summary,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            activeEntry.action?.let { action ->
                                Spacer(Modifier.height(AppDimens.Space4))
                                AppButton(
                                    onClick = { onNavigate(action.target) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(action.label, style = MaterialTheme.typography.labelLarge)
                                    Spacer(Modifier.width(AppDimens.Space6))
                                    AppIcon(
                                        icon = AppIcons.ArrowUpRightFromSquare,
                                        contentDescription = null,
                                        size = AppDimens.IconSizeSmall
                                    )
                                }
                            }
                        }

                        KbSectionCard(
                            title = stringResource(R.string.kb_how_it_works),
                            cardTag = "kb_details_card",
                            toggleTag = "kb_details_toggle",
                            bodyTag = "kb_details_body",
                            stateKey = "${activeEntry.id}:details",
                            defaultExpanded = true
                        ) {
                            activeEntry.details.forEach { line ->
                                Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        activeEntry.table?.let { table ->
                            KbSectionCard(
                                title = stringResource(R.string.kb_quick_reference),
                                cardTag = "kb_table_card",
                                toggleTag = "kb_table_toggle",
                                bodyTag = "kb_table_body",
                                stateKey = "${activeEntry.id}:table"
                            ) {
                                KbReferenceTable(table = table)
                            }
                        }

                        if (activeEntry.mistakes.isNotEmpty()) {
                            KbSectionCard(
                                title = stringResource(R.string.kb_common_mistakes),
                                cardTag = "kb_mistakes_card",
                                toggleTag = "kb_mistakes_toggle",
                                bodyTag = "kb_mistakes_body",
                                stateKey = "${activeEntry.id}:mistakes",
                                borderColor = AppTheme.colors.warning.copy(alpha = 0.5f)
                            ) {
                                activeEntry.mistakes.forEach { mistake ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                                        Text(
                                            text = "!",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.warning,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = mistake,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        activeEntry.appTip?.let { tip ->
                            KbSectionCard(
                                title = stringResource(R.string.kb_using_in_app),
                                cardTag = "kb_tip_card",
                                toggleTag = "kb_tip_toggle",
                                bodyTag = "kb_tip_body",
                                stateKey = "${activeEntry.id}:tip",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = tip,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        val related = activeEntry.relatedIds.mapNotNull { rid -> entries.firstOrNull { it.id == rid } }
                        if (related.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                                Text(
                                    text = stringResource(R.string.kb_related_topics),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                related.forEach { rel ->
                                    AppCard(
                                        onClick = { selectTopic(rel.id) },
                                        contentPadding = PaddingValues(horizontal = AppDimens.Space12, vertical = AppDimens.Space10)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = rel.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            AppIcon(
                                                icon = AppIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                size = AppDimens.IconSizeSmall
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (prevEntry != null || nextEntry != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.Space10)
                            ) {
                                if (prevEntry != null) {
                                    AppCard(
                                        onClick = { selectTopic(prevEntry.id) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(AppDimens.Space12)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                                        ) {
                                            AppIcon(
                                                icon = AppIcons.ArrowLeft,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                size = AppDimens.IconSizeSmall
                                            )
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(R.string.action_previous),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = prevEntry.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }

                                if (nextEntry != null) {
                                    AppCard(
                                        onClick = { selectTopic(nextEntry.id) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(AppDimens.Space12)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                horizontalAlignment = Alignment.End
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.action_next),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = nextEntry.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            AppIcon(
                                                icon = AppIcons.ArrowRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                size = AppDimens.IconSizeSmall
                                            )
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        Spacer(Modifier.height(AppDimens.Space16))
                    }
                }
            }
        }
    }
}

// Below this reader-pane width the reference table's fixed columns no longer fit without
// sideways scrolling, so each row becomes a stacked step card instead (see KbReferenceTable).
private val KB_TABLE_STACK_BREAKPOINT = 600.dp

/**
 * One reader section as a disclosure card, in the house pattern (MechanicsCard, SkillsCard):
 * a full-width toggle row with a rotating chevron and a spoken expanded state, the body
 * composed only while open. State is saveable per article and section, so opening an
 * article's table does not reopen the next article's. Only [defaultExpanded] differs per
 * section — the "How it works" body opens by default because it *is* the article; the
 * reference table, mistakes and tip wait for a tap.
 */
@Composable
internal fun KbSectionCard(
    title: String,
    cardTag: String,
    toggleTag: String,
    bodyTag: String,
    stateKey: String,
    defaultExpanded: Boolean = false,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(stateKey) { mutableStateOf(defaultExpanded) }
    AppCard(
        modifier = Modifier.testTag(cardTag),
        containerColor = containerColor,
        borderColor = borderColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .clickable { expanded = !expanded }
                .heightIn(min = AppDimens.TouchTargetMin)
                .testTag(toggleTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            AppIcon(
                icon = AppIcons.ChevronDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.graphicsLayer { rotationZ = if (expanded) 180f else 0f }
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppDimens.Space8)
                    .testTag(bodyTag),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                content()
            }
        }
    }
}

/**
 * An article's quick-reference table. Wide panes keep the columnar table (fixed-width columns
 * in a horizontal scroll); below [KB_TABLE_STACK_BREAKPOINT] each row becomes a stacked step
 * card — first cell as the card title, the rest as header-labelled lines — so a phone-width
 * reader never has to pan sideways to finish a row.
 */
@Composable
internal fun KbReferenceTable(table: KnowledgeTable, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth < KB_TABLE_STACK_BREAKPOINT) {
            Column(
                modifier = Modifier.testTag("kb_table_stacked"),
                verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
            ) {
                table.rows.forEachIndexed { index, row ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kb_table_row_$index"),
                        shape = AppShapes.Card,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(AppDimens.Space12),
                            verticalArrangement = Arrangement.spacedBy(AppDimens.Space6)
                        ) {
                            row.firstOrNull()?.takeIf { it.isNotBlank() }?.let { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            row.drop(1).forEachIndexed { offset, cell ->
                                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.Space2)) {
                                    table.headers.getOrNull(offset + 1)
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { header ->
                                            Text(
                                                text = header,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    Text(
                                        text = cell,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("kb_table_wide"),
                shape = AppShapes.CardLarge,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    val colCount = table.headers.size
                    val colWidth = if (colCount >= 4) 130.dp else 160.dp
                    Row(
                        modifier = Modifier.padding(horizontal = AppDimens.Space12, vertical = AppDimens.Space10),
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                    ) {
                        table.headers.forEach { header ->
                            Text(
                                text = header,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(colWidth)
                            )
                        }
                    }
                    table.rows.forEach { row ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.padding(horizontal = AppDimens.Space12, vertical = AppDimens.Space10),
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.Space12)
                        ) {
                            row.forEachIndexed { cIdx, cell ->
                                Text(
                                    text = cell,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (cIdx == 0) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (cIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.width(colWidth)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
