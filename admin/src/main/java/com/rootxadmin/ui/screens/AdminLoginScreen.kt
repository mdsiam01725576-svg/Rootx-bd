package com.rootxadmin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rootxadmin.ui.AdminUiState
import com.rootxadmin.ui.components.AdminGlassCard
import com.rootxadmin.ui.components.AdminNeonButton
import com.rootxadmin.ui.components.AdminStatusPill
import com.rootxadmin.ui.theme.AdminAmber
import com.rootxadmin.ui.theme.AdminBg
import com.rootxadmin.ui.theme.AdminBorder
import com.rootxadmin.ui.theme.AdminCyan
import com.rootxadmin.ui.theme.AdminGreen
import com.rootxadmin.ui.theme.AdminMagenta
import com.rootxadmin.ui.theme.AdminMuted
import com.rootxadmin.ui.theme.AdminPurple
import com.rootxadmin.ui.theme.AdminRed
import com.rootxadmin.ui.theme.AdminWhite

@Composable
fun AdminLoginScreen(
    state: AdminUiState,
    onCheckServer: (String) -> Unit,
    onSubmit: (serverUrl: String, username: String, password: String, isSetup: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var serverUrl by remember(state.lastServerUrl) { mutableStateOf(state.lastServerUrl) }
    var username by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF120429), AdminBg, Color(0xFF060110)))
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        AdminGlassCard(
            useRgbBorder = true,
            corner = 20.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(AdminPurple.copy(alpha = 0.22f))
                        .border(2.dp, Brush.linearGradient(listOf(AdminCyan, AdminMagenta)), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AdminPanelSettings,
                        contentDescription = "ROOTX Admin",
                        tint = AdminCyan,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "ROOTX BD ADMIN",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        color = AdminWhite
                    )
                    Text(
                        text = "REMOTE CONTROL & LICENSE CONSOLE",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = AdminCyan
                    )
                }

                if (state.setupModeChecked) {
                    AdminStatusPill(
                        text = if (state.setupRequired) "FIRST-RUN SETUP REQUIRED"
                        else if (state.envManaged) "ENV-PROTECTED SERVER"
                        else "SERVER READY",
                        color = if (state.setupRequired) AdminAmber else AdminGreen
                    )
                }

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    singleLine = true,
                    label = { Text("Server URL (HTTPS only)", fontSize = 12.sp) },
                    placeholder = { Text("https://api.yourdomain.com", color = AdminMuted, fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null, tint = AdminCyan) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AdminCyan,
                        unfocusedBorderColor = AdminBorder,
                        focusedTextColor = AdminWhite,
                        unfocusedTextColor = AdminWhite
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_server_url_input")
                )

                AdminNeonButton(
                    label = if (state.isAuthBusy) "Checking..." else "Check Server Status",
                    accent = AdminPurple,
                    icon = Icons.Filled.Refresh,
                    enabled = !state.isAuthBusy && serverUrl.isNotBlank(),
                    onClick = { onCheckServer(serverUrl) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_check_server_button")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    singleLine = true,
                    label = { Text("Admin Username", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null, tint = AdminMagenta) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AdminMagenta,
                        unfocusedBorderColor = AdminBorder,
                        focusedTextColor = AdminWhite,
                        unfocusedTextColor = AdminWhite
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_username_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = {
                        Text(
                            if (state.setupRequired) "Create Strong Admin Password" else "Admin Password",
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = AdminGreen) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                tint = AdminMuted
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AdminGreen,
                        unfocusedBorderColor = AdminBorder,
                        focusedTextColor = AdminWhite,
                        unfocusedTextColor = AdminWhite
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_password_input")
                )

                if (!state.authError.isNullOrBlank()) {
                    Text(
                        text = state.authError,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AdminRed,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AdminRed.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                if (state.isAuthBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = AdminCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Connecting securely...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = AdminCyan
                        )
                    }
                }

                AdminNeonButton(
                    label = if (state.setupRequired) "CLAIM ADMIN & SIGN IN" else "SIGN IN TO CONSOLE",
                    accent = if (state.setupRequired) AdminAmber else AdminCyan,
                    enabled = !state.isAuthBusy && serverUrl.isNotBlank() && username.isNotBlank() && password.length >= 6,
                    onClick = { onSubmit(serverUrl, username, password, state.setupRequired) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_login_submit_button")
                )

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Zero credentials embedded • Keystore AES-256-GCM session • Owner: Siam",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = AdminMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
