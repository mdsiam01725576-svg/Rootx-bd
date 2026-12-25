package com.rootxadmin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootxadmin.ui.AdminUiState
import com.rootxadmin.ui.components.AdminGlassCard
import com.rootxadmin.ui.components.AdminStatusPill
import com.rootxadmin.ui.theme.AdminAmber
import com.rootxadmin.ui.theme.AdminBorder
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminGreen
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminRed
import com.rootxadmin.ui.theme.AdminWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsTab(
    state: AdminUiState,
    modifier: Modifier = Modifier
) {
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.logs.isEmpty()) {
            item {
                AdminGlassCard(accent = AdminBorder, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No audit logs yet", fontWeight = FontWeight.Bold, color = AdminWhite)
                        Text("All admin actions are logged immutably on the server.", fontSize = 12.sp, color = AdminMuted)
                    }
                }
            }
        }
        items(state.logs, key = { it.id }) { log ->
            val accent = when {
                log.action.contains("BAN") || log.action.contains("DELETE") -> AdminRed
                log.action.contains("ROTATE") || log.action.contains("REMOVE") -> AdminAmber
                log.action.contains("CREATE") || log.action.contains("LOGIN") -> AdminGreen
                else -> AdminCyan
            }
            AdminGlassCard(accent = accent, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AdminStatusPill(text = log.action, color = accent)
                        Text(
                            text = if (log.createdAtMillis > 0L) fmt.format(Date(log.createdAtMillis)) else "",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = AdminMuted
                        )
                    }
                    Text(
                        text = "${log.adminUsername} → ${log.target}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = AdminWhite
                    )
                    if (log.detail.isNotBlank()) {
                        Text(text = log.detail, fontSize = 11.sp, color = AdminMuted)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}
