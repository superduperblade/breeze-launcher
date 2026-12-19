@file:OptIn(ExperimentalTvMaterial3Api::class)

package org.breeze.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private data class PlaceholderRow(val title: String, val items: List<String>)

private val placeholderRows = listOf(
    PlaceholderRow("Continue watching", listOf("Wholphin", "Resume", "Placeholder")),
    PlaceholderRow("Latest additions", listOf("Movies", "Shows", "Library")),
    PlaceholderRow("Apps", listOf("Wholphin", "SmartTube", "Player", "Browser")),
)

@Composable
fun BreezeHomeScreen() {
    var focusedItem by remember { mutableStateOf("Continue watching") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF111927), Color(0xFF05070C)),
                ),
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Hero banner placeholder — will be driven by the focused item's Jellyfin artwork.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF1C3352), Color(0xFF0A0F18)),
                        ),
                    )
                    .padding(horizontal = 48.dp, vertical = 36.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Column {
                    Text(
                        text = "BREEZE OS",
                        color = Color(0xFF7FD7FF),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = focusedItem,
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Your media, apps and family profiles in one place.",
                        color = Color(0xFFB9C7DA),
                        fontSize = 16.sp,
                    )
                }
            }

            Column(
                modifier = Modifier.padding(top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                placeholderRows.forEach { row ->
                    Text(
                        text = row.title,
                        color = Color(0xFFB9C7DA),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 48.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(row.items) { item ->
                            Card(
                                onClick = { focusedItem = item },
                                modifier = Modifier.size(width = 190.dp, height = 108.dp),
                                shape = CardDefaults.shape(shape = RoundedCornerShape(14.dp)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF243B57), Color(0xFF111C2B)),
                                            ),
                                        )
                                        .padding(14.dp),
                                    contentAlignment = Alignment.BottomStart,
                                ) {
                                    Text(
                                        text = item,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
