package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CrimsonBurn
import com.example.ui.theme.EmeraldCipher
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.VaultBorder
import com.example.ui.theme.VaultCharcoal
import com.example.ui.theme.VaultObsidian
import com.example.ui.theme.VaultSlate
import com.example.ui.theme.VaultTextPrimary
import com.example.ui.theme.VaultTextSecondary

@Composable
fun VaultLockOverlay(
    onVerifyPin: (String, (Boolean) -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    // Intercept back press so locked vault cannot be dismissed without PIN
    BackHandler(enabled = true) {}

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun appendDigit(digit: String) {
        if (enteredPin.length >= 6) return
        errorMessage = null
        val updated = enteredPin + digit
        enteredPin = updated
        if (updated.length == 6) {
            onVerifyPin(updated) { success ->
                if (!success) {
                    errorMessage = "PIN 码错误，请重试"
                    enteredPin = ""
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Surface(
                color = EmeraldContainer,
                shape = CircleShape,
                border = BorderStroke(1.dp, EmeraldCipher),
                modifier = Modifier.size(68.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "已锁定",
                        tint = EmeraldGlow,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("密信加密金库已锁定", style = MaterialTheme.typography.headlineSmall, color = VaultTextPrimary)
                Spacer(Modifier.height(4.dp))
                Text("请输入 6 位安全 PIN 解锁本地加密会话", style = MaterialTheme.typography.bodySmall, color = VaultTextSecondary)
            }

            // 6 PIN Indicator Dots
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(6) { idx ->
                    val filled = idx < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (filled) EmeraldGlow else VaultSlate)
                    )
                }
            }

            if (errorMessage != null) {
                Text(errorMessage!!, style = MaterialTheme.typography.bodySmall, color = CrimsonBurn)
            } else {
                Spacer(Modifier.height(16.dp))
            }

            // Tactile Numeric Keypad
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("", "0", "DEL")
            )
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { key ->
                            when (key) {
                                "" -> Spacer(Modifier.size(68.dp))
                                "DEL" -> Surface(
                                    color = VaultCharcoal,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, VaultBorder),
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clickable {
                                            if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                                        }
                                        .testTag("pin_key_backspace")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Backspace,
                                            contentDescription = "退格",
                                            tint = VaultTextPrimary
                                        )
                                    }
                                }
                                else -> Surface(
                                    color = VaultCharcoal,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, VaultBorder),
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clickable { appendDigit(key) }
                                        .testTag("pin_key_$key")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = key,
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = VaultTextPrimary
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
}
