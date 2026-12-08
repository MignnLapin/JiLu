package com.mignnlapin.jilu.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mignnlapin.jilu.data.Settings
import java.security.MessageDigest

@Composable
fun AmapKeyDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var key by remember { mutableStateOf(currentKey) }
    val sha1 = remember { signatureSha1(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("高德地图 Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("请用以下信息在高德开放平台申请 Key：", style = MaterialTheme.typography.bodyMedium)
                Text(
                    context.packageName,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
                Text(
                    "SHA-1: $sha1",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString("包名: ${context.packageName}\nSHA-1: $sha1"))
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                }) {
                    Text("复制包名和 SHA-1")
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (key.isBlank()) {
                    Toast.makeText(context, "Key 不能为空", Toast.LENGTH_SHORT).show()
                } else {
                    Settings.setAmapKey(context, key)
                    onSaved(key.trim())
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun signatureSha1(context: Context): String {
    return try {
        val manager = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners ?: emptyArray()
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
                ?: emptyArray()
        }
        if (signatures.isEmpty()) return "unknown"
        val digest = MessageDigest.getInstance("SHA-1").digest(signatures[0].toByteArray())
        digest.joinToString(":") { String.format("%02X", it) }
    } catch (e: Exception) {
        "unknown"
    }
}
