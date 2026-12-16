package com.snapspend.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette

private data class AddOption(
    val icon: ImageVector,
    val title: String,
    val hint: String,
    val run: () -> Unit,
)

@Composable
fun AddSheet(
    visible: Boolean,
    onClose: () -> Unit,
    onScan: () -> Unit,
    onGallery: () -> Unit,
    onAddExpense: () -> Unit,
    onAddMoney: () -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        BackHandler(enabled = visible) { onClose() }
        val c = LocalSnapPalette.current
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val options =
            listOf(
                AddOption(Icons.Filled.DocumentScanner, "Scan receipt", "Long receipts can have several pages") {
                    onClose()
                    onScan()
                },
                AddOption(Icons.Filled.PhotoLibrary, "From gallery", "Each photo becomes its own expense") {
                    onClose()
                    onGallery()
                },
                AddOption(Icons.Filled.EditNote, "Add expense", "By hand, a transfer or a pass") {
                    onClose()
                    onAddExpense()
                },
                AddOption(Icons.Filled.Savings, "Add money", "Money in, raises the main balance") {
                    onClose()
                    onAddMoney()
                },
            )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color(0x73242D35))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onClose,
                    ).semantics { contentDescription = "Close" },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier =
                    Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp + bottomInset)
                        .fillMaxWidth()
                        .shadow(12.dp, RoundedCornerShape(24.dp))
                        .background(c.card, RoundedCornerShape(24.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ).padding(horizontal = 8.dp, vertical = 12.dp),
            ) {
                SnapText(
                    text = "Add",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = c.text,
                    fontSize = 18f,
                    fontWeight = 600,
                    lineHeight = 24f,
                )
                options.forEachIndexed { index, option ->
                    if (index > 0) {
                        Box(
                            modifier =
                                Modifier
                                    .padding(horizontal = 16.dp)
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(c.border),
                        )
                    }
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (pressed) c.field else Color.Transparent,
                                    RoundedCornerShape(12.dp),
                                ).clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = option.run,
                                ).semantics {
                                    contentDescription = "${option.title}. ${option.hint}"
                                }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        IconBox(tint = if (index == 0) c.primarySoft else null) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                tint = if (index == 0) c.onPrimarySoft else c.text,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SnapText(
                                text = option.title,
                                color = c.text,
                                fontSize = 16f,
                                fontWeight = 600,
                                lineHeight = 20f,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            SnapText(
                                text = option.hint,
                                color = c.muted,
                                fontSize = 13f,
                                lineHeight = 18f,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = c.faint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}
