package com.mlbb.plus.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.mlbb.plus.R
import com.mlbb.plus.ui.icons.AppIcon
import com.mlbb.plus.ui.icons.AppIcons
import com.mlbb.plus.ui.theme.AppDimens

/** Shared "Clear" toolbar action shown when an explorer has active filters or non-default sort. */
@Composable
internal fun ExplorerClearFiltersButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppTextButton(
        onClick = onClick,
        modifier = modifier
    ) {
        Text(
            text = stringResource(R.string.action_clear),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/** Shared grid/list toggle button used in the Heroes and Items explorer toolbars. */
@Composable
internal fun ExplorerLayoutToggleButton(
    isGrid: Boolean,
    @StringRes currentLabelRes: Int,
    @StringRes nextLabelRes: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppTextButton(
        onClick = onToggle,
        modifier = modifier
    ) {
        AppIcon(
            icon = if (isGrid) AppIcons.ListCheck else AppIcons.LayerGroup,
            contentDescription = stringResource(
                R.string.a11y_switch_view,
                stringResource(nextLabelRes)
            ),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            size = AppDimens.IconSizeSmall
        )
        Text(
            text = stringResource(currentLabelRes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Shared sort button + dropdown menu used in the Heroes and Items explorer toolbars. */
@Composable
internal fun <T> ExplorerSortMenu(
    options: List<T>,
    selected: T,
    defaultOption: T,
    @StringRes selectedLabelRes: Int,
    optionLabelRes: (T) -> Int,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        AppTextButton(
            onClick = { expanded = true },
            modifier = modifier
        ) {
            AppIcon(
                icon = AppIcons.ArrowDownWideShort,
                contentDescription = null,
                tint = if (selected == defaultOption) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
                size = AppDimens.IconSizeSmall
            )
            Text(
                text = stringResource(selectedLabelRes),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                val isSelected = selected == option
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(optionLabelRes(option)),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    trailingIcon = {
                        if (isSelected) {
                            AppIcon(
                                icon = AppIcons.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                size = AppDimens.IconSizeSmall
                            )
                        }
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}
