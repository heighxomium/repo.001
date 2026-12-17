package com.mlbb.plus.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mlbb.plus.ui.components.AppCard
import com.mlbb.plus.ui.components.appDividerColor
import com.mlbb.plus.ui.components.appHairlineBorder
import com.mlbb.plus.ui.components.appHairlineColor
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.model.KnowledgeTable
import com.mlbb.plus.ui.theme.AppDimens
import com.mlbb.plus.ui.theme.AppShapes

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
    borderColor: Color = appHairlineColor(),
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
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                HorizontalDivider(color = appDividerColor())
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
                        border = appHairlineBorder()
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
                border = appHairlineBorder()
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
                        HorizontalDivider(color = appDividerColor())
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
