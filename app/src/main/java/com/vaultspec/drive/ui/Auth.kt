package com.vaultspec.drive.ui

import com.vaultspec.drive.data.DeviceKind
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.delay
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import me.vaultspec.account.NameStatus
import me.vaultspec.account.NewAccountResult
import javax.crypto.Cipher

// ─── Root ────────────────────────────────────────────────────────────────────

/** Everything before the drive, then the drive itself. */
@Composable
fun DriveRoot(model: AccountModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val activity = LocalContext.current as FragmentActivity
    model.biometricsAvailable = remember { canUseBiometrics(activity) }
    AnimatedContent(model.screen, transitionSpec = { fadeIn() togetherWith fadeOut() },
                    contentKey = { it::class }, label = "screen") { screen ->
        when (screen) {
            Screen.Welcome -> Welcome(model)
            Screen.SignIn -> SignIn(model)
            is Screen.TwoFactor -> TwoFactor(model, screen)
            is Screen.Approve -> Approve(model, screen)
            Screen.SignUp -> SignUp(model)
            is Screen.RecoveryKey -> RecoveryKey(model, screen.made)
            is Screen.OfferBiometrics -> OfferBiometrics(model, screen)
            is Screen.Locked -> Locked(model, screen)
            is Screen.Open -> FilesApp(screen.live, model.incoming, onIncomingHandled = { model.incoming = emptyList() }, onSignOut = { model.viewModelScope.launch { model.signOut() } })
        }
    }
}

// ─── Screens ─────────────────────────────────────────────────────────────────

@Composable
private fun Welcome(model: AccountModel) {
    AuthPage(brand = false) {
        Spacer(Modifier.height(Space.xl))
        DriveLogo(72.dp)
        Spacer(Modifier.height(Space.xl))
        Text("VaultSpec Drive", style = MaterialTheme.typography.labelLarge, color = Palette.muted)
        Spacer(Modifier.height(Space.sm))
        Text("Your files. Readable only by you.", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(Space.md))
        Text("Files, folder names and photos are encrypted on this ${DeviceKind.noun} with post-quantum keys before they leave it. Only your devices can open them.",
             style = MaterialTheme.typography.bodyLarge, color = Palette.muted)
        Spacer(Modifier.height(40.dp))
        PrimaryButton("Create your address", null, { model.go(Screen.SignUp) }, Modifier.fillMaxWidth(), tall = true)
        Spacer(Modifier.height(Space.md))
        SecondaryButton("Sign in", null, { model.go(Screen.SignIn) }, Modifier.fillMaxWidth().heightIn(min = 56.dp))
    }
}

@Composable
private fun SignIn(model: AccountModel) {
    var name by rememberSaveable { mutableStateOf(model.lastName) }
    var password by rememberSaveable { mutableStateOf("") }
    val work = rememberWork()
    val submit = { work.run { model.signIn(name, password) } }
    AuthPage(onBack = { model.go(Screen.Welcome) }) {
        Title("Sign in", "Your files are encrypted for keys only your devices hold. Signing in opens them here.")
        Field("Username or address", name, { name = it }, placeholder = "you@vaultspecmail.com", type = KeyboardType.Email,
              autofocus = name.isEmpty(), ime = ImeAction.Next)
        Field("Password", password, { password = it }, secret = true, autofocus = name.isNotEmpty(), ime = ImeAction.Go, onIme = submit)
        ErrorText(work.error)
        PrimaryButton(if (work.busy) "Opening your files…" else "Sign in", null, { if (!work.busy && name.isNotBlank() && password.isNotEmpty()) submit() },
                      Modifier.fillMaxWidth(), tall = true)
        Spacer(Modifier.height(Space.lg))
        SwitchLine("New to VaultSpec?", "Create your address") { model.go(Screen.SignUp) }
    }
}

/** Waiting for the phone: VaultSpec Authenticator shows three numbers, and the person taps this one. */
@Composable
private fun Approve(model: AccountModel, screen: Screen.Approve) {
    val expires = remember(screen.approval) { System.currentTimeMillis() + screen.approval.expiresIn * 1000L }
    var left by remember(screen.approval) { mutableStateOf(screen.approval.expiresIn) }
    var problem by remember(screen.approval) { mutableStateOf<String?>(null) }
    val work = rememberWork()
    LaunchedEffect(screen.approval) {
        kotlinx.coroutines.delay(1500)
        var late = 0
        while (problem == null) {
            try {
                if (model.checkPhone(screen.pending, screen.approval)) return@LaunchedEffect
            } catch (e: UserException) {
                problem = e.message; return@LaunchedEffect
            }
            left = ((expires - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0)
            // It may be approved just in time, so the server says when it's too late; a few more tries if it can't be reached
            if (left == 0 && ++late > 5) { problem = "The request expired before it was approved."; return@LaunchedEffect }
            kotlinx.coroutines.delay(2000)
        }
    }
    LaunchedEffect(screen.approval) {
        while (left > 0) { kotlinx.coroutines.delay(1000); left = ((expires - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0) }
    }
    AuthPage(onBack = { model.go(Screen.SignIn) }) {
        Title(if (problem != null) "Not approved" else "Approve on your phone",
              problem ?: "Open the notification from VaultSpec Authenticator and tap this number to sign in to VaultSpec Drive.")
        if (problem == null) {
            Text("${screen.approval.number}", fontSize = 64.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                 modifier = Modifier.fillMaxWidth().padding(vertical = Space.lg).semantics { contentDescription = "Number ${screen.approval.number}" })
            Hint("Waiting for your phone · ${left / 60}:${(left % 60).toString().padStart(2, '0')}", live = true)
        } else {
            PrimaryButton(if (work.busy) "Sending…" else "Send a new request", null, { work.run { model.askPhoneAgain(screen.pending) } },
                          Modifier.fillMaxWidth(), tall = true)
        }
        ErrorText(work.error)
        Spacer(Modifier.height(Space.lg))
        SecondaryButton("Use a code instead", null, { model.go(Screen.TwoFactor(screen.pending)) }, Modifier.fillMaxWidth().heightIn(min = 56.dp))
    }
}

@Composable
private fun TwoFactor(model: AccountModel, screen: Screen.TwoFactor) {
    var code by rememberSaveable { mutableStateOf("") }
    val work = rememberWork()
    val submit = { work.run { model.completeTwoFactor(screen.pending, code) } }
    AuthPage(onBack = { model.go(Screen.SignIn) }) {
        Title("Two-step sign-in", "Enter the code from your authenticator app, or one of your recovery codes.")
        Field("Code", code, { code = it }, type = KeyboardType.Ascii, autofocus = true, ime = ImeAction.Go, onIme = submit, monospace = true)
        ErrorText(work.error)
        PrimaryButton(if (work.busy) "Checking…" else "Continue", null, { if (!work.busy && code.isNotBlank()) submit() }, Modifier.fillMaxWidth(), tall = true)
    }
}

private sealed interface NameCheck {
    data object Idle : NameCheck
    data object Checking : NameCheck
    data class Ok(val name: String) : NameCheck
    data class Bad(val text: String) : NameCheck
}

@Composable
private fun SignUp(model: AccountModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var domain by rememberSaveable { mutableStateOf(AccountModel.DOMAINS[0]) }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var check by remember { mutableStateOf<NameCheck>(NameCheck.Idle) }
    val work = rememberWork()

    LaunchedEffect(name) {
        val typed = name.trim()
        if (typed.isEmpty()) { check = NameCheck.Idle; return@LaunchedEffect }
        check = NameCheck.Checking
        delay(350)
        check = runCatching { model.checkName(typed) }.fold(
            onSuccess = {
                when (it) {
                    is NameStatus.Available -> NameCheck.Ok(it.name)
                    NameStatus.Taken -> NameCheck.Bad("That name is taken. Try another.")
                    is NameStatus.Unavailable -> NameCheck.Bad(AccountModel.NAME_PROBLEM[it.problem] ?: "That name can't be used.")
                }
            },
            onFailure = { NameCheck.Idle },
        )
    }

    val submit = { work.run(busyText = "Making your keys…") { model.signUp(name, domain, password, confirm) } }
    AuthPage(onBack = { model.go(Screen.Welcome) }) {
        Title("Create your address", "One VaultSpec account for Drive, Mail, Pass and Authenticator. Your keys are made on this ${DeviceKind.noun}.")
        Label("Username")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Input(name, { name = it.filterNot(Char::isWhitespace).take(32) }, placeholder = "yourname", type = KeyboardType.Email,
                      capitalization = KeyboardCapitalization.None, autofocus = true, ime = ImeAction.Next, label = "Username")
            }
            Text("@", style = MaterialTheme.typography.bodyLarge, color = Palette.muted, modifier = Modifier.padding(horizontal = Space.sm))
            DomainPicker(domain) { domain = it }
        }
        val other = AccountModel.DOMAINS.first { it != domain }
        val hint = when (val c = check) {
            is NameCheck.Ok -> "${c.name}@$domain is yours to take. ${c.name.lowercase()}@$other comes with it."
            is NameCheck.Bad -> c.text
            NameCheck.Checking -> "Checking…"
            NameCheck.Idle -> "Letters, digits and . - _ · 3 to 32 characters."
        }
        Hint(hint, color = when (check) { is NameCheck.Ok -> Palette.success; is NameCheck.Bad -> Palette.danger; else -> Palette.muted }, live = true)

        Field("Password", password, { password = it }, secret = true, newPassword = true, ime = ImeAction.Next)
        Hint("At least ${AccountModel.MIN_PASSWORD} characters. It never reaches VaultSpec, so we can't reset it.")
        Field("Type it again", confirm, { confirm = it }, secret = true, newPassword = true, ime = ImeAction.Go,
              onIme = { if (check is NameCheck.Ok) submit() })
        ErrorText(work.error)
        val ready = check is NameCheck.Ok && password.isNotEmpty() && confirm.isNotEmpty()
        PrimaryButton(work.busyText ?: "Create account", null, { if (ready && !work.busy) submit() },
                      Modifier.fillMaxWidth(), tall = true, enabled = ready || work.busy)
        Spacer(Modifier.height(Space.md))
        Terms()
        Spacer(Modifier.height(Space.lg))
        SwitchLine("Already have an account?", "Sign in") { model.go(Screen.SignIn) }
    }
}

/** Shown once: the only way back in without the password. Nothing continues until it's saved. */
@Composable
private fun RecoveryKey(model: AccountModel, made: NewAccountResult) {
    val context = LocalContext.current
    var saved by rememberSaveable { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val work = rememberWork()
    val address = made.signedIn.account.mainAddress ?: made.signedIn.account.username.orEmpty()
    LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }

    AuthPage {
        Title("Save your recovery key", null)
        Text(buildAnnotatedString {
            append("If you forget your password, this key gets you back into ")
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.text)) { append(address) }
            append(". We can't reset it for you.")
        }, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
        Spacer(Modifier.height(Space.lg))
        // Four groups to a line, so a line never breaks inside a group
        val shown = made.recoveryKey.split('-').chunked(4).joinToString("-\n") { it.joinToString("-") }
        Text(shown, fontFamily = FontFamily.Monospace, fontSize = 17.sp, lineHeight = 28.sp, color = Palette.text,
             textAlign = TextAlign.Center,
             modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.medium)).background(Palette.surface)
                 .border(1.dp, Palette.outline, RoundedCornerShape(Radius.medium)).padding(Space.lg)
                 .semantics { contentDescription = "Recovery key: " + made.recoveryKey.toList().joinToString(" ") })
        Spacer(Modifier.height(Space.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            SecondaryButton(if (copied) "Copied" else "Copy", if (copied) Lucide.Check else Lucide.Copy, {
                copySensitive(context, made.recoveryKey); copied = true
            }, Modifier.weight(1f))
            SecondaryButton("Share", Lucide.Share2, { shareKit(context, address, made.recoveryKey) }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(Space.lg))
        CheckRow(saved, { saved = it }, "I've saved my recovery key somewhere safe.")
        ErrorText(work.error)
        PrimaryButton(if (work.busy) "Opening your files…" else "Open my drive", null, { if (saved && !work.busy) work.run { model.finishSignUp(made) } },
                      Modifier.fillMaxWidth(), tall = true, enabled = saved)
    }
}

@Composable
private fun OfferBiometrics(model: AccountModel, screen: Screen.OfferBiometrics) {
    val activity = LocalContext.current as FragmentActivity
    var error by remember { mutableStateOf<String?>(null) }
    AuthPage {
        Spacer(Modifier.height(Space.xl))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radius.large)).background(Palette.raised), contentAlignment = Alignment.Center) {
            Icon(Lucide.FingerprintPattern, null, Modifier.size(30.dp), tint = Palette.accentText)
        }
        Spacer(Modifier.height(Space.xl))
        Title("Open Drive with your fingerprint or face?",
              "Your drive keys are locked on this ${DeviceKind.noun} with a key kept in its secure hardware, which only your fingerprint or face can use. Without it, Drive asks for your password each time it opens.")
        ErrorText(error)
        PrimaryButton("Use fingerprint or face", Lucide.FingerprintPattern, {
            error = null
            runCatching { model.biometricEnrolCipher() }.onSuccess { cipher ->
                authenticate(activity, cipher, "Turn on biometric unlock") { model.enableBiometrics(screen.live, it) }
            }.onFailure { error = "This ${DeviceKind.noun} couldn't set that up. You can keep using your password." }
        }, Modifier.fillMaxWidth(), tall = true)
        Spacer(Modifier.height(Space.md))
        SecondaryButton("Not now", null, { model.declineBiometrics(screen.live) }, Modifier.fillMaxWidth().heightIn(min = 56.dp))
    }
}

@Composable
private fun Locked(model: AccountModel, screen: Screen.Locked) {
    val activity = LocalContext.current as FragmentActivity
    var password by rememberSaveable { mutableStateOf("") }
    val work = rememberWork()
    val scope = rememberCoroutineScope()
    fun biometric() {
        val cipher = model.biometricUnlockCipher() ?: run { work.error = "Biometric unlock was turned off on this ${DeviceKind.noun}. Use your password."; return }
        authenticate(activity, cipher, "Open VaultSpec Drive") { c -> work.run { model.unlockWithBiometrics(c) } }
    }
    LaunchedEffect(Unit) { if (screen.biometrics) biometric() }
    val submit = { work.run { model.unlockWithPassword(password) } }

    AuthPage {
        Spacer(Modifier.height(Space.lg))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(Radius.large)).background(Palette.raised), contentAlignment = Alignment.Center) {
            Icon(Lucide.LockKeyhole, null, Modifier.size(28.dp), tint = Palette.accentText)
        }
        Spacer(Modifier.height(Space.xl))
        Title("Drive is locked", null)
        Text(buildAnnotatedString {
            append("Signed in as ")
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.text)) { append(screen.name) }
            append(". Unlock to open your files on this ${DeviceKind.noun}.")
        }, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
        Spacer(Modifier.height(Space.lg))
        if (screen.biometrics) {
            PrimaryButton(if (work.busy) "Opening your files…" else "Unlock with fingerprint or face", Lucide.FingerprintPattern,
                          { if (!work.busy) biometric() }, Modifier.fillMaxWidth(), tall = true)
            Spacer(Modifier.height(Space.lg))
            Text("Or use your password", style = MaterialTheme.typography.labelMedium, color = Palette.muted)
        }
        Field("Password", password, { password = it }, secret = true, ime = ImeAction.Go, onIme = submit, autofocus = !screen.biometrics)
        ErrorText(work.error ?: screen.note)
        if (screen.biometrics) SecondaryButton(if (work.busy) "Opening your files…" else "Unlock", null, { if (!work.busy && password.isNotEmpty()) submit() },
                                               Modifier.fillMaxWidth().heightIn(min = 56.dp))
        else PrimaryButton(if (work.busy) "Opening your files…" else "Unlock", null, { if (!work.busy && password.isNotEmpty()) submit() },
                           Modifier.fillMaxWidth(), tall = true)
        Spacer(Modifier.height(Space.lg))
        LinkButton("Use another account", Modifier.align(Alignment.CenterHorizontally)) { scope.launch { model.forgetAccount() } }
    }
}

// ─── Biometrics ──────────────────────────────────────────────────────────────

fun canUseBiometrics(activity: FragmentActivity) =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

/** The system prompt; on success the Keystore cipher is unlocked for one operation. */
fun authenticate(activity: FragmentActivity, cipher: Cipher, title: String, onSuccess: (Cipher) -> Unit) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { result.cryptoObject?.cipher?.let(onSuccess) }
    })
    val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).setNegativeButtonText("Use password")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build()
    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
}

// ─── Pieces ──────────────────────────────────────────────────────────────────

/** One async action with its busy state and error, as each web form has. */
private class Work(private val launch: (suspend () -> Unit) -> Unit) {
    var busy by mutableStateOf(false)
    var busyText by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    fun run(busyText: String? = null, block: suspend () -> Unit) {
        if (busy) return
        busy = true; this.busyText = busyText; error = null
        launch {
            try { block() } catch (e: UserException) { error = e.message } catch (e: Exception) { error = e.message ?: "Something went wrong. Try again." }
            finally { busy = false; this.busyText = null }
        }
    }
}

@Composable
private fun rememberWork(): Work {
    val scope = rememberCoroutineScope()
    return remember { Work { block -> scope.launch { block() } } }
}

/** A centred, scrolling column with the brand at the top: the phone version of the web's auth card. */
@Composable
private fun AuthPage(brand: Boolean = true, onBack: (() -> Unit)? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Palette.background).systemBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = Space.lg)) {
            if (brand) {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        IconButton(onBack, Modifier.padding(end = Space.xs).semantics { contentDescription = "Back" }) {
                            Icon(Lucide.ArrowLeft, null, Modifier.size(20.dp), tint = Palette.text)
                        }
                    }
                    DriveLogo(30.dp)
                    Spacer(Modifier.width(Space.md))
                    Text("VaultSpec Drive", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(Space.xl))
            }
            content()
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun Title(title: String, lede: String?) {
    Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    if (lede != null) {
        Spacer(Modifier.height(Space.sm))
        Text(lede, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    }
    Spacer(Modifier.height(Space.lg))
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.body, modifier = Modifier.padding(top = Space.md, bottom = Space.sm))

@Composable
private fun Hint(text: String, color: Color = Palette.muted, live: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color,
         modifier = Modifier.padding(top = Space.sm).then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier))

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, placeholder: String = "", secret: Boolean = false,
                  newPassword: Boolean = false, type: KeyboardType = KeyboardType.Text, autofocus: Boolean = false,
                  ime: ImeAction = ImeAction.Next, onIme: (() -> Unit)? = null, monospace: Boolean = false) {
    Label(label)
    Input(value, onChange, placeholder, secret, newPassword, type, KeyboardCapitalization.None, autofocus, ime, onIme, monospace, label)
}

@Composable
internal fun Input(value: String, onChange: (String) -> Unit, placeholder: String = "", secret: Boolean = false, newPassword: Boolean = false,
                  type: KeyboardType = KeyboardType.Text, capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
                  autofocus: Boolean = false, ime: ImeAction = ImeAction.Next, onIme: (() -> Unit)? = null, monospace: Boolean = false,
                  label: String) {
    val p = Palette
    var shown by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autofocus) runCatching { focus.requestFocus() } }
    val shape = RoundedCornerShape(Radius.small)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(p.surface).border(1.dp, p.strong, shape).padding(start = Space.lg),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            val style = MaterialTheme.typography.bodyLarge.copy(color = p.text, fontFamily = if (monospace) FontFamily.Monospace else null)
            if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style.copy(color = p.faint))
            BasicTextField(value, onChange, singleLine = true, textStyle = style, cursorBrush = SolidColor(p.accentText),
                visualTransformation = if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(capitalization = capitalization, autoCorrectEnabled = false,
                    keyboardType = if (secret) KeyboardType.Password else type, imeAction = ime),
                keyboardActions = KeyboardActions(onAny = { onIme?.invoke() ?: defaultKeyboardAction(ime) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label })
        }
        if (secret) {
            IconButton({ shown = !shown }) {
                Icon(if (shown) Lucide.EyeOff else Lucide.Eye, if (shown) "Hide password" else "Show password", Modifier.size(18.dp), tint = p.muted)
            }
        } else Spacer(Modifier.width(Space.lg))
    }
}

@Composable
private fun DomainPicker(domain: String, onPick: (String) -> Unit) {
    val p = Palette
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radius.small)
    Box {
        Row(Modifier.heightIn(min = 52.dp).clip(shape).background(p.surface).border(1.dp, p.strong, shape)
                .clickable(role = Role.DropdownList) { open = true }.semantics { contentDescription = "Domain, $domain" }.padding(horizontal = Space.md),
            verticalAlignment = Alignment.CenterVertically) {
            Text(domain, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(Space.xs))
            Icon(Lucide.ChevronDown, null, Modifier.size(16.dp), tint = p.muted)
        }
        DropdownMenu(open, { open = false }, containerColor = p.raised) {
            for (d in AccountModel.DOMAINS) DropdownMenuItem(text = { Text(d) }, onClick = { onPick(d); open = false },
                trailingIcon = if (d == domain) ({ Icon(Lucide.Check, null, Modifier.size(16.dp), tint = p.accentText) }) else null)
        }
    }
}

@Composable
private fun ErrorText(text: String?) {
    if (text == null) { Spacer(Modifier.height(Space.lg)); return }
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.danger,
         modifier = Modifier.padding(vertical = Space.md).semantics { liveRegion = LiveRegionMode.Assertive })
}

@Composable
private fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, label: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.small)).clickable(role = Role.Checkbox) { onChange(!checked) }
            .padding(vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = Palette.accent, uncheckedColor = Palette.strong))
        Spacer(Modifier.width(Space.sm))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LinkButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).clip(Pill).clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.md),
        contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.accentText)
    }
}

@Composable
private fun SwitchLine(lead: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(lead, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
        LinkButton(action, onClick = onClick)
    }
}

@Composable
private fun Terms() {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text("By creating an account, you agree to the", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        LinkButton("terms") { open(context, "https://vaultspec.me/terms/") }
        Text("and", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        LinkButton("privacy policy") { open(context, "https://vaultspec.me/privacy/") }
    }
}

private fun open(context: Context, url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

/** Copies the key, marked sensitive so Android doesn't show it in the clipboard preview. */
private fun copySensitive(context: Context, text: String) {
    val clip = ClipData.newPlainText("Recovery key", text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}

/** The recovery kit as text, to save in a password manager or notes app the person chooses. */
private fun shareKit(context: Context, address: String, key: String) {
    val text = "VaultSpec recovery kit\n\nAccount: $address\nRecovery key: $key\n\nKeep this somewhere safe and offline. If you forget your password, it gets you back into your VaultSpec account and every VaultSpec app, your files included.\n"
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text); putExtra(Intent.EXTRA_SUBJECT, "VaultSpec recovery kit") }
    runCatching { context.startActivity(Intent.createChooser(send, "Save your recovery kit")) }
}

