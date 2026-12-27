/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventDetail
import org.avium.calendar.data.RecurrenceEditScope
import org.avium.calendar.data.RecurrenceOption
import org.avium.calendar.data.ReminderOption

private val URL_REGEX = Regex("https?://[^\\s\u4E00-\u9FFF<>\"]+")

private data class EventDetailRowModel(
    val icon: ImageVector,
    val text: String,
    val accentIcon: Boolean = false,
    val alignTop: Boolean = false,
    val isSelectableDescription: Boolean = false,
    val trailingIcon: ImageVector? = null,
    val trailingContentDescription: String? = null,
    val onClick: (() -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EventDetailSheet(
    detail: EventDetail,
    onDismiss: () -> Unit,
    onEdit: (RecurrenceEditScope) -> Unit,
    onDeleteSingleOccurrence: () -> Unit,
    onDeleteSeries: () -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEditScopeDialog by remember { mutableStateOf(false) }

    val isRecurring = !detail.rrule.isNullOrBlank()
    val accent = Color(detail.displayColor or 0xFF000000.toInt())
    val dateTimeText = DateTimeFormatting.formatDetailDateTime(
        context = context,
        startMillis = detail.startMillis,
        endMillis = detail.endMillis,
        allDay = detail.allDay,
        is24Hour = is24Hour,
    )
    val recurrenceText = RecurrenceOption.formatSummary(context, detail.rrule)
    val reminderText = if (detail.reminderMinutes.isEmpty()) {
        null
    } else {
        ReminderOption.formatMinutesList(context, detail.reminderMinutes, detail.allDay)
    }
    val openMapsDesc = stringResource(R.string.open_in_maps)
    val linkColor = MaterialTheme.colorScheme.primary

    val shareSummaryText = remember(detail, dateTimeText, recurrenceText) {
        buildString {
            append(detail.title.ifBlank { context.getString(R.string.untitled_event) })
            append('\n')
            append(dateTimeText)
            if (recurrenceText != null) {
                append(" (")
                append(recurrenceText)
                append(')')
            }
            if (detail.location.isNotBlank()) {
                append('\n')
                append(context.getString(R.string.location_label))
                append(": ")
                append(detail.location)
            }
            if (detail.description.isNotBlank()) {
                append('\n')
                append(context.getString(R.string.description_label))
                append(": ")
                append(detail.description)
            }
        }
    }

    val detailRows = buildList {
        add(
            EventDetailRowModel(
                icon = Icons.Rounded.Schedule,
                text = dateTimeText,
                accentIcon = true,
            ),
        )
        if (recurrenceText != null) {
            add(
                EventDetailRowModel(
                    icon = Icons.Rounded.Repeat,
                    text = recurrenceText,
                ),
            )
        }
        if (reminderText != null) {
            add(
                EventDetailRowModel(
                    icon = Icons.Rounded.Notifications,
                    text = reminderText,
                ),
            )
        }
        if (detail.location.isNotBlank()) {
            add(
                EventDetailRowModel(
                    icon = Icons.Rounded.LocationOn,
                    text = detail.location,
                    accentIcon = true,
                    trailingIcon = Icons.Rounded.OpenInNew,
                    trailingContentDescription = openMapsDesc,
                    onClick = {
                        val geoUri = Uri.parse("geo:0,0?q=${Uri.encode(detail.location)}")
                        val launched = runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                        }.isSuccess
                        if (!launched) {
                            Toast.makeText(context, R.string.no_maps_app, Toast.LENGTH_SHORT).show()
                        }
                    },
                ),
            )
        }
        if (detail.description.isNotBlank()) {
            add(
                EventDetailRowModel(
                    icon = Icons.Rounded.Notes,
                    text = detail.description,
                    alignTop = true,
                    isSelectableDescription = true,
                ),
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(
                        horizontal = if (metrics.isCompactWidth) 16.dp else 20.dp,
                        vertical = 8.dp,
                    ),
            ) {
                // Calendar badge pill (un-crowded full width row)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                        Text(
                            text = detail.calendarName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!detail.canEdit) {
                            Text(
                                text = "\u00B7 ${stringResource(R.string.read_only_calendar)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = detail.title.ifBlank { stringResource(R.string.untitled_event) },
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Official MD3E segmented list of event details
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    detailRows.forEachIndexed { index, row ->
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = detailRows.size,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            onClick = row.onClick,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = if (row.alignTop) Alignment.Top else Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = row.icon,
                                    contentDescription = null,
                                    tint = if (row.accentIcon) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .padding(top = if (row.alignTop) 2.dp else 0.dp)
                                        .size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                if (row.isSelectableDescription) {
                                    val linkedText = remember(row.text, linkColor) {
                                        buildLinkifiedText(row.text, linkColor, context)
                                    }
                                    SelectionContainer(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = linkedText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                } else {
                                    Text(
                                        text = row.text,
                                        style = if (row.alignTop) {
                                            MaterialTheme.typography.bodyMedium
                                        } else {
                                            MaterialTheme.typography.bodyLarge
                                        },
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (row.trailingIcon != null) {
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Icon(
                                        imageVector = row.trailingIcon,
                                        contentDescription = row.trailingContentDescription,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Copy & Share expressive tonal buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 8.dp else 10.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(detail.title, shareSummaryText))
                            Toast.makeText(context, R.string.event_copied, Toast.LENGTH_SHORT).show()
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.copy_event),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, detail.title)
                                putExtra(Intent.EXTRA_TEXT, shareSummaryText)
                            }
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(sendIntent, context.getString(R.string.share_event)),
                                )
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.share_event),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (detail.canEdit) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 8.dp else 10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            shapes = ButtonDefaults.shapes(),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.delete),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Button(
                            onClick = {
                                if (isRecurring) {
                                    showEditScopeDialog = true
                                } else {
                                    onEdit(RecurrenceEditScope.SINGLE_EVENT)
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.edit),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showDeleteConfirm) {
        if (isRecurring) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                shape = RoundedCornerShape(28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(
                        text = stringResource(R.string.delete_event_title),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        ExpressiveSegmentedItemSurface(
                            index = 0,
                            count = 2,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                            onClick = {
                                showDeleteConfirm = false
                                onDeleteSingleOccurrence()
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.delete_this_occurrence),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                        ExpressiveSegmentedItemSurface(
                            index = 1,
                            count = 2,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                            onClick = {
                                showDeleteConfirm = false
                                onDeleteSeries()
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.delete_all_occurrences),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                },
                confirmButton = {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = false },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                shape = RoundedCornerShape(28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(
                        text = stringResource(R.string.delete_event_title),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                    )
                },
                text = { Text(text = stringResource(R.string.delete_event_message)) },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteConfirm = false
                            onDeleteSeries()
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Text(text = stringResource(R.string.delete))
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = false },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                },
            )
        }
    }

    if (showEditScopeDialog) {
        AlertDialog(
            onDismissRequest = { showEditScopeDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.edit_recurring_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = 2,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                        onClick = {
                            showEditScopeDialog = false
                            onEdit(RecurrenceEditScope.SINGLE_INSTANCE)
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.edit_this_occurrence),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                    ExpressiveSegmentedItemSurface(
                        index = 1,
                        count = 2,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                        onClick = {
                            showEditScopeDialog = false
                            onEdit(RecurrenceEditScope.ALL_IN_SERIES)
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.edit_all_occurrences),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showEditScopeDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun buildLinkifiedText(
    raw: String,
    linkColor: Color,
    context: Context,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in URL_REGEX.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val cleaned = match.value.trimEnd('.', ',', ';', ')', ']', '!', '?')
        val trailingLen = match.value.length - cleaned.length
        if (cleaned.isNotEmpty()) {
            withLink(
                LinkAnnotation.Url(
                    url = cleaned,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        ),
                    ),
                    linkInteractionListener = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cleaned)))
                        }
                    },
                ),
            ) {
                append(cleaned)
            }
        }
        if (trailingLen > 0) {
            append(match.value.substring(cleaned.length))
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        append(raw.substring(cursor))
    }
}
