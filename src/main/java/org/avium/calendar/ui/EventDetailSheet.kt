/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventDetail
import org.avium.calendar.data.RecurrenceOption
import org.avium.calendar.data.ReminderOption

private data class EventDetailRowModel(
    val icon: ImageVector,
    val text: String,
    val accentIcon: Boolean = false,
    val alignTop: Boolean = false,
    val trailingIcon: ImageVector? = null,
    val trailingContentDescription: String? = null,
    val onClick: (() -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailSheet(
    detail: EventDetail,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDeleteConfirm by remember { mutableStateOf(false) }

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
        detail.reminderMinutes.joinToString(", ") { ReminderOption.formatMinutes(context, it) }
    }
    val openMapsDesc = stringResource(R.string.open_in_maps)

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
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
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
                ),
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
                // Calendar badge pill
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

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = detail.title.ifBlank { stringResource(R.string.untitled_event) },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                Spacer(modifier = Modifier.height(18.dp))

                // MD3E segmented list of event details (24dp outer / 6dp inner / 2dp gap)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    detailRows.forEachIndexed { index, row ->
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = detailRows.size,
                            onClick = row.onClick,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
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

                if (detail.canEdit) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 8.dp else 10.dp),
                    ) {
                        ExpressivePressSurface(
                            onClick = { showDeleteConfirm = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.error,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                            pressedScale = 0.94f,
                            hapticType = HapticFeedbackType.TextHandleMove,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.delete),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        ExpressivePressSurface(
                            onClick = onEdit,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            pressedScale = 0.94f,
                            hapticType = HapticFeedbackType.TextHandleMove,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.edit),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(text = stringResource(R.string.delete_event_title)) },
            text = {
                Text(
                    text = if (!detail.rrule.isNullOrBlank()) {
                        stringResource(R.string.delete_recurring_message)
                    } else {
                        stringResource(R.string.delete_event_message)
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}
