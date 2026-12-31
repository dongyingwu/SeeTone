package com.seetone.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seetone.app.data.FolderStore
import com.seetone.app.data.RadioStationResult
import com.seetone.app.data.SmbBrowseResult
import com.seetone.app.data.SmbDiscoveredServer
import com.seetone.app.data.SmbShareListResult
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.RadioStationConfig
import com.seetone.app.model.SleepTimerOption
import com.seetone.app.model.SmbConfig
import com.seetone.app.ui.theme.SeeToneColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
fun AddSourcePickerDialog(
    onDismiss: () -> Unit,
    onPickFileBrowser: () -> Unit,
    onPickSmb: () -> Unit,
    onPickRadio: () -> Unit
) {
    val s = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SeeToneColors.Surface,
        title = {
            Text(s.chooseSourceTitle, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SourceOptionCard(
                    icon = Icons.Outlined.FolderOpen,
                    tint = SeeToneColors.LocalBadge,
                    title = s.sourceFileBrowser,
                    subtitle = s.sourceFileBrowserDesc,
                    onClick = {
                        onDismiss()
                        onPickFileBrowser()
                    }
                )
                SourceOptionCard(
                    icon = Icons.Outlined.Dns,
                    tint = SeeToneColors.SmbBadge,
                    title = s.sourceSmb,
                    subtitle = s.sourceSmbDesc,
                    onClick = {
                        onDismiss()
                        onPickSmb()
                    }
                )
                SourceOptionCard(
                    icon = Icons.Outlined.Radio,
                    tint = SeeToneColors.RadioBadge,
                    title = s.sourceRadio,
                    subtitle = s.sourceRadioDesc,
                    onClick = {
                        onDismiss()
                        onPickRadio()
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        }
    )
}

@Composable
private fun SourceOptionCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = SeeToneColors.SurfaceVariant,
        border = BorderStroke(1.dp, SeeToneColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = SeeToneColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SeeToneColors.TextSecondary
                )
            }
        }
    }
}

private enum class SmbWizardStep {
    DISCOVER,
    AUTH,
    SHARES,
    BROWSE
}

@Composable
fun SmbBrowserDialog(
    editing: FolderEntry?,
    existingPassword: String,
    onGetSavedHost: (host: String) -> FolderStore.SavedSmbHost?,
    onGetSavedPassword: (host: String) -> String,
    onDiscover: () -> Flow<List<SmbDiscoveredServer>>,
    onListShares: suspend (host: String, port: Int, guest: Boolean, username: String, password: String, domain: String, preferSmb1: Boolean) -> Result<SmbShareListResult>,
    onBrowse: suspend (config: SmbConfig, password: String) -> Result<SmbBrowseResult>,
    onDismiss: () -> Unit,
    onSave: (displayName: String, config: SmbConfig, password: String, keepExistingPassword: Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val init = editing?.smbConfig

    var step by remember {
        mutableStateOf(if (editing == null) SmbWizardStep.DISCOVER else SmbWizardStep.AUTH)
    }

    // Discovery state
    var scanToken by remember { mutableIntStateOf(0) }
    var isScanning by remember { mutableStateOf(editing == null) }
    var servers by remember { mutableStateOf<List<SmbDiscoveredServer>>(emptyList()) }
    var showManualHost by remember { mutableStateOf(false) }

    // Connection / auth state
    var host by remember { mutableStateOf(init?.host.orEmpty()) }
    var portText by remember { mutableStateOf((init?.port ?: 445).toString()) }
    var guest by remember { mutableStateOf(init?.guest ?: false) }
    var username by remember { mutableStateOf(init?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf(init?.domain.orEmpty()) }
    var preferSmb1 by remember { mutableStateOf(init?.preferSmb1 ?: false) }
    var tryingGuest by remember { mutableStateOf(false) }

    // Shares / browse state
    var shares by remember { mutableStateOf<List<String>>(emptyList()) }
    var manualShare by remember { mutableStateOf(init?.share.orEmpty()) }
    var activeShare by remember { mutableStateOf(init?.share.orEmpty()) }
    var activePath by remember { mutableStateOf(init?.path?.trim('/', '\\').orEmpty()) }
    var displayName by remember { mutableStateOf(editing?.displayName.orEmpty()) }
    var browseResult by remember { mutableStateOf<SmbBrowseResult?>(null) }

    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    fun currentPort(): Int = portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 445
    fun effectivePassword(): String = when {
        guest -> ""
        password.isNotEmpty() -> password
        editing != null && existingPassword.isNotEmpty() -> existingPassword
        else -> onGetSavedPassword(host)
    }

    fun connectAndListShares(
        targetHost: String,
        targetPort: Int,
        useGuest: Boolean,
        overrideUsername: String = username,
        overridePassword: String = effectivePassword(),
        overrideDomain: String = domain,
        overridePreferSmb1: Boolean = preferSmb1,
        fallBackToAuthOnFailure: Boolean
    ) {
        val cleanHost = targetHost.trim()
        if (cleanHost.isEmpty()) {
            errorMsg = s.smbValidationError
            return
        }
        host = cleanHost
        portText = targetPort.toString()
        guest = useGuest
        username = overrideUsername
        domain = overrideDomain
        preferSmb1 = overridePreferSmb1
        if (overridePassword.isNotEmpty() && password.isEmpty()) {
            password = overridePassword
        }
        isBusy = true
        tryingGuest = useGuest && fallBackToAuthOnFailure
        errorMsg = null
        infoMsg = null
        scope.launch {
            val res = onListShares(
                cleanHost,
                targetPort,
                useGuest,
                overrideUsername.trim(),
                if (useGuest) "" else overridePassword,
                overrideDomain.trim(),
                overridePreferSmb1
            )
            isBusy = false
            tryingGuest = false
            res.fold(
                onSuccess = { listResult ->
                    shares = listResult.shares
                    if (listResult.usedSmb1) preferSmb1 = true
                    step = SmbWizardStep.SHARES
                },
                onFailure = { err ->
                    if (fallBackToAuthOnFailure) {
                        val saved = onGetSavedHost(cleanHost)
                        guest = saved?.guest ?: false
                        if (saved != null) {
                            username = saved.username
                            domain = saved.domain
                            preferSmb1 = saved.preferSmb1
                        }
                        infoMsg = if (useGuest) s.smbGuestFailedHint else err.message
                        step = SmbWizardStep.AUTH
                    } else {
                        errorMsg = err.message ?: s.errorUnknown
                    }
                }
            )
        }
    }

    fun connectToServerSmart(targetHost: String, discoveredPort: Int) {
        val saved = onGetSavedHost(targetHost)
        val savedPw = onGetSavedPassword(targetHost)
        if (saved != null && (saved.guest || savedPw.isNotEmpty())) {
            if (saved.lastShare.isNotBlank() && manualShare.isBlank()) {
                manualShare = saved.lastShare
            }
            connectAndListShares(
                targetHost = targetHost,
                targetPort = if (saved.port > 0) saved.port else discoveredPort,
                useGuest = saved.guest,
                overrideUsername = saved.username,
                overridePassword = savedPw,
                overrideDomain = saved.domain,
                overridePreferSmb1 = saved.preferSmb1,
                fallBackToAuthOnFailure = true
            )
        } else {
            if (saved != null) {
                username = saved.username
                domain = saved.domain
                preferSmb1 = saved.preferSmb1
            }
            connectAndListShares(
                targetHost = targetHost,
                targetPort = discoveredPort,
                useGuest = true,
                overridePreferSmb1 = (discoveredPort == 139) || (saved?.preferSmb1 == true),
                fallBackToAuthOnFailure = true
            )
        }
    }

    fun openDirectory(shareName: String, relPath: String) {
        val cleanShare = shareName.trim().trim('/', '\\')
        if (cleanShare.isEmpty()) {
            errorMsg = s.smbValidationError
            return
        }
        val cleanPath = relPath.trim().replace('\\', '/').trim('/')
        activeShare = cleanShare
        activePath = cleanPath
        isBusy = true
        errorMsg = null
        infoMsg = null
        scope.launch {
            val cfg = SmbConfig(
                host = host.trim(),
                port = currentPort(),
                share = cleanShare,
                path = cleanPath,
                username = username.trim(),
                domain = domain.trim(),
                guest = guest,
                preferSmb1 = preferSmb1
            )
            val res = onBrowse(cfg, effectivePassword())
            isBusy = false
            res.fold(
                onSuccess = { result ->
                    browseResult = result
                    if (result.usedSmb1) preferSmb1 = true
                    step = SmbWizardStep.BROWSE
                },
                onFailure = { err ->
                    errorMsg = err.message ?: s.errorUnknown
                }
            )
        }
    }

    // Automatically scan the LAN whenever the dialog opens for adding (or user taps Rescan)
    LaunchedEffect(step, scanToken) {
        if (step == SmbWizardStep.DISCOVER) {
            isScanning = true
            servers = emptyList()
            onDiscover().collect { list ->
                servers = list
            }
            isScanning = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SeeToneColors.Surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (step != SmbWizardStep.DISCOVER && editing == null) {
                    IconButton(
                        onClick = {
                            errorMsg = null
                            infoMsg = null
                            step = when (step) {
                                SmbWizardStep.AUTH -> SmbWizardStep.DISCOVER
                                SmbWizardStep.SHARES -> SmbWizardStep.DISCOVER
                                SmbWizardStep.BROWSE -> SmbWizardStep.SHARES
                                SmbWizardStep.DISCOVER -> SmbWizardStep.DISCOVER
                            }
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = s.back,
                            tint = SeeToneColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = when {
                        editing != null && step == SmbWizardStep.AUTH -> s.smbEditTitle
                        step == SmbWizardStep.AUTH -> s.smbAuthTitle(host)
                        step == SmbWizardStep.SHARES -> s.smbSharesTitle(host)
                        step == SmbWizardStep.BROWSE -> activePath.trim('/').substringAfterLast('/').ifEmpty { activeShare }
                        else -> s.smbBrowserTitle
                    },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (step == SmbWizardStep.BROWSE) Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                            else Modifier
                        )
                )
                if (step == SmbWizardStep.DISCOVER) {
                    IconButton(
                        onClick = { scanToken++ },
                        enabled = !isScanning,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = s.smbRescan,
                            tint = if (isScanning) SeeToneColors.TextMuted else SeeToneColors.Accent
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (step) {
                    SmbWizardStep.DISCOVER -> {
                        if (isScanning || tryingGuest) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = SeeToneColors.Accent,
                                trackColor = SeeToneColors.SurfaceVariant
                            )
                            Text(
                                text = if (tryingGuest) s.smbTryingGuest else s.smbScanning,
                                style = MaterialTheme.typography.bodySmall,
                                color = SeeToneColors.TextSecondary
                            )
                        } else if (servers.isNotEmpty()) {
                            Text(
                                text = s.smbServersFound(servers.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = SeeToneColors.Success
                            )
                        }

                        if (servers.isEmpty() && !isScanning) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SeeToneColors.SurfaceVariant,
                                border = BorderStroke(1.dp, SeeToneColors.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = s.smbNoServersFound,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SeeToneColors.TextSecondary
                                    )
                                    OutlinedButton(onClick = { scanToken++ }) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(s.smbRescan)
                                    }
                                }
                            }
                        } else {
                            servers.forEach { server ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isBusy) {
                                            connectToServerSmart(server.host, server.port)
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = SeeToneColors.SurfaceVariant,
                                    border = BorderStroke(1.dp, SeeToneColors.Border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Dns,
                                            contentDescription = null,
                                            tint = SeeToneColors.SmbBadge,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = server.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = SeeToneColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (server.name != server.host) {
                                                Text(
                                                    text = server.host,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SeeToneColors.TextMuted
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Outlined.ChevronRight,
                                            contentDescription = null,
                                            tint = SeeToneColors.TextMuted
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = SeeToneColors.Divider.copy(alpha = 0.5f))

                        TextButton(
                            onClick = { showManualHost = !showManualHost },
                            modifier = Modifier.align(Alignment.Start)
                        ) {
                            Text(s.smbManualHostToggle, style = MaterialTheme.typography.labelMedium)
                        }

                        if (showManualHost) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = host,
                                    onValueChange = { host = it },
                                    label = { Text(s.smbManualHostHint) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { portText = it.filter { c -> c.isDigit() } },
                                    label = { Text(s.smbPortLabel) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(82.dp)
                                )
                            }
                            Button(
                                onClick = {
                                    connectToServerSmart(host, currentPort())
                                },
                                enabled = !isBusy && host.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(s.connect)
                            }
                        }
                    }

                    SmbWizardStep.AUTH -> {
                        infoMsg?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = SeeToneColors.Amber
                            )
                        }
                        if (editing != null) {
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it },
                                label = { Text(s.smbDisplayNameOptional) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = host,
                                    onValueChange = { host = it },
                                    label = { Text(s.smbManualHostHint) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { portText = it.filter { c -> c.isDigit() } },
                                    label = { Text(s.smbPortLabel) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(82.dp)
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { guest = !guest }
                        ) {
                            Checkbox(checked = guest, onCheckedChange = { guest = it })
                            Text(s.smbUseGuest, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { preferSmb1 = !preferSmb1 }
                        ) {
                            Checkbox(checked = preferSmb1, onCheckedChange = { preferSmb1 = it })
                            Text(s.smbPreferSmb1, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!guest) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text(s.smbUsername) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(s.smbPassword) },
                                placeholder = if (editing != null) {
                                    { Text(s.smbPasswordKeepHint, style = MaterialTheme.typography.bodySmall) }
                                } else null,
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = domain,
                                onValueChange = { domain = it },
                                label = { Text(s.smbDomainOptional) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Button(
                            onClick = {
                                connectAndListShares(
                                    targetHost = host,
                                    targetPort = currentPort(),
                                    useGuest = guest,
                                    overrideUsername = username,
                                    overridePassword = effectivePassword(),
                                    overrideDomain = domain,
                                    overridePreferSmb1 = preferSmb1,
                                    fallBackToAuthOnFailure = false
                                )
                            },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(s.smbLoading)
                            } else {
                                Text(s.connect)
                            }
                        }
                        if (editing != null && activeShare.isNotBlank()) {
                            OutlinedButton(
                                onClick = { openDirectory(activeShare, activePath) },
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("$activeShare${if (activePath.isNotEmpty()) "/$activePath" else ""}")
                            }
                        }
                    }

                    SmbWizardStep.SHARES -> {
                        if (isBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = SeeToneColors.Accent)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    errorMsg = null
                                    infoMsg = null
                                    step = SmbWizardStep.AUTH
                                }
                            ) {
                                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.smbSignInAgain, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (shares.isEmpty()) {
                            Text(
                                text = s.smbNoSharesFound,
                                style = MaterialTheme.typography.bodySmall,
                                color = SeeToneColors.TextSecondary
                            )
                        } else {
                            shares.forEach { shareName ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isBusy) {
                                            openDirectory(shareName, "")
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = SeeToneColors.SurfaceVariant,
                                    border = BorderStroke(1.dp, SeeToneColors.Border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Storage,
                                            contentDescription = null,
                                            tint = SeeToneColors.SmbBadge,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = shareName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = SeeToneColors.TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.ChevronRight,
                                            contentDescription = null,
                                            tint = SeeToneColors.TextMuted
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = SeeToneColors.Divider.copy(alpha = 0.5f))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualShare,
                                onValueChange = { manualShare = it },
                                label = { Text(s.smbManualShareLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { openDirectory(manualShare, "") },
                                enabled = !isBusy && manualShare.isNotBlank()
                            ) {
                                Text(s.smbOpenShare)
                            }
                        }
                    }

                    SmbWizardStep.BROWSE -> {
                        if (isBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = SeeToneColors.Accent)
                        }
                        val currentFolderName = activePath.trim('/').substringAfterLast('/').ifEmpty { activeShare }
                        Text(
                            text = currentFolderName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = SeeToneColors.Accent,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        browseResult?.let { result ->
                            Text(
                                text = s.smbDirectMediaCount(result.directMediaCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (result.directMediaCount > 0) SeeToneColors.Success else SeeToneColors.TextSecondary
                            )
                        }
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text(s.smbDisplayNameOptional) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (activePath.isNotEmpty()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isBusy) {
                                        val parent = activePath.substringBeforeLast('/', "")
                                        openDirectory(activeShare, parent)
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = SeeToneColors.TextPrimary
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = null,
                                        tint = SeeToneColors.Background,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = s.smbParentFolder,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SeeToneColors.Background
                                    )
                                }
                            }
                        }
                        val subdirs = browseResult?.subdirectories.orEmpty()
                        if (subdirs.isNotEmpty()) {
                            Text(
                                text = s.smbSubfoldersHeader,
                                style = MaterialTheme.typography.labelSmall,
                                color = SeeToneColors.TextMuted
                            )
                            subdirs.forEach { dir ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isBusy) {
                                            val next = if (activePath.isEmpty()) dir else "$activePath/$dir"
                                            openDirectory(activeShare, next)
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = SeeToneColors.SurfaceVariant,
                                    border = BorderStroke(1.dp, SeeToneColors.Border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Folder,
                                            contentDescription = null,
                                            tint = SeeToneColors.Amber,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = dir,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = SeeToneColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.ChevronRight,
                                            contentDescription = null,
                                            tint = SeeToneColors.TextMuted
                                        )
                                    }
                                }
                            }
                        } else if (!isBusy) {
                            Text(
                                text = s.smbNoSubfolders,
                                style = MaterialTheme.typography.labelSmall,
                                color = SeeToneColors.TextMuted
                            )
                        }
                    }
                }

                errorMsg?.let { msg ->
                    Text(
                        text = msg,
                        color = SeeToneColors.Danger,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        },
        confirmButton = {
            when {
                step == SmbWizardStep.BROWSE -> {
                    Button(
                        enabled = !isBusy && host.isNotBlank() && activeShare.isNotBlank(),
                        onClick = {
                            val cfg = SmbConfig(
                                host = host.trim(),
                                port = currentPort(),
                                share = activeShare.trim(),
                                path = activePath.trim().replace('/', '\\').trim('\\'),
                                username = username.trim(),
                                domain = domain.trim(),
                                guest = guest,
                                preferSmb1 = preferSmb1
                            )
                            onSave(
                                displayName,
                                cfg,
                                password,
                                editing != null && password.isEmpty()
                            )
                        }
                    ) {
                        Text(if (editing == null) s.smbAddThisFolder else s.save)
                    }
                }
                editing != null && step == SmbWizardStep.AUTH -> {
                    Button(
                        enabled = !isBusy && host.isNotBlank() && activeShare.isNotBlank(),
                        onClick = {
                            val cfg = SmbConfig(
                                host = host.trim(),
                                port = currentPort(),
                                share = activeShare.trim(),
                                path = activePath.trim().replace('/', '\\').trim('\\'),
                                username = username.trim(),
                                domain = domain.trim(),
                                guest = guest,
                                preferSmb1 = preferSmb1
                            )
                            onSave(
                                displayName,
                                cfg,
                                password,
                                password.isEmpty()
                            )
                        }
                    ) {
                        Text(s.save)
                    }
                }
            }
        }
    )
}

@Composable
fun RadioSearchDialog(
    onSearch: suspend (String) -> Result<List<RadioStationResult>>,
    onDismiss: () -> Unit,
    onAddStation: (name: String, config: RadioStationConfig) -> Unit
) {
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<RadioStationResult>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var showManual by remember { mutableStateOf(false) }
    var manualName by remember { mutableStateOf("") }
    var manualUrl by remember { mutableStateOf("") }

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        searching = true
        hasSearched = true
        errorMsg = null
        scope.launch {
            val res = onSearch(q)
            searching = false
            res.fold(
                onSuccess = { results = it },
                onFailure = { err ->
                    results = emptyList()
                    errorMsg = err.message ?: s.errorUnknown
                }
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SeeToneColors.Surface,
        icon = { Icon(Icons.Outlined.Radio, contentDescription = null, tint = SeeToneColors.RadioBadge) },
        title = { Text(s.radioSearchTitle, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(s.radioSearchHint) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { runSearch() },
                        enabled = !searching && query.isNotBlank()
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = s.radioSearchButton, modifier = Modifier.size(18.dp))
                    }
                }

                if (searching) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = SeeToneColors.RadioBadge,
                        trackColor = SeeToneColors.SurfaceVariant
                    )
                    Text(
                        text = s.radioSearching,
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.TextSecondary
                    )
                }

                errorMsg?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.Danger
                    )
                }

                if (!searching && !hasSearched) {
                    Text(
                        text = s.radioSearchPrompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.TextSecondary
                    )
                } else if (!searching && hasSearched && results.isEmpty() && errorMsg == null) {
                    Text(
                        text = s.radioNoResults,
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.TextSecondary
                    )
                }

                results.forEach { station ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onAddStation(station.name, station.toConfig())
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = SeeToneColors.SurfaceVariant,
                        border = BorderStroke(1.dp, SeeToneColors.Border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Radio,
                                contentDescription = null,
                                tint = SeeToneColors.RadioBadge,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = station.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SeeToneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (station.subtitleBadge.isNotEmpty()) {
                                    Text(
                                        text = station.subtitleBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SeeToneColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = s.add,
                                tint = SeeToneColors.Accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = SeeToneColors.Border)

                TextButton(
                    onClick = { showManual = !showManual },
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(s.radioManualToggle, style = MaterialTheme.typography.labelMedium)
                }

                if (showManual) {
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        label = { Text(s.radioManualNameHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualUrl,
                        onValueChange = { manualUrl = it },
                        label = { Text(s.radioManualUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val cleanName = manualName.trim()
                            val cleanUrl = manualUrl.trim()
                            if (cleanName.isEmpty() || (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://"))) {
                                errorMsg = s.radioManualInvalidUrl
                                return@Button
                            }
                            onAddStation(
                                cleanName,
                                RadioStationConfig(
                                    stationUuid = cleanUrl,
                                    streamUrl = cleanUrl,
                                    isHls = cleanUrl.lowercase().contains(".m3u8")
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(s.add)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.close) }
        }
    )
}

@Composable
fun SleepTimerDialog(
    current: SleepTimerOption,
    onDismiss: () -> Unit,
    onSelect: (SleepTimerOption) -> Unit
) {
    val s = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SeeToneColors.Surface,
        icon = { Icon(Icons.Outlined.Timer, contentDescription = null, tint = SeeToneColors.Amber) },
        title = { Text(s.sleepTimerTitle, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SleepTimerOption.entries.forEach { opt ->
                    val selected = opt == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(opt)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = s.sleepTimerOptionLabel(opt),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (selected) SeeToneColors.Amber else SeeToneColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = SeeToneColors.Amber,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.close) }
        }
    )
}
