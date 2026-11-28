package com.vedantinvest.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vedantinvest.app.data.AppUser
import com.vedantinvest.app.data.AuthRepository
import com.vedantinvest.app.data.CodeChallenge
import com.vedantinvest.app.data.LoginException
import com.vedantinvest.app.data.LoginStart
import com.vedantinvest.app.ui.components.ErrorText
import com.vedantinvest.app.ui.components.Field
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val INACTIVE = "This account is not active. Contact your administrator."

private enum class Step { Password, Code, Forgot, Reset }

/**
 * Sign in with User ID (or email) and password. From 9 AM to 6 PM IST the website's API then
 * emails a 6-digit code that must be entered; at other times the password is enough.
 */
@Composable
fun LoginScreen(onSignedIn: (AppUser) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(Step.Password) }
    var userId by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var challenge by remember { mutableStateOf<CodeChallenge?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var resendIn by remember { mutableIntStateOf(0) }
    var newPassword by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(resendIn) {
        if (resendIn > 0) {
            delay(1000)
            resendIn -= 1
        }
    }

    fun attempt(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (e: LoginException) {
                error = e.message
                if (e.expired) {
                    step = Step.Password
                    code = ""
                }
            } catch (e: Exception) {
                error = "Couldn't sign in. Check your connection and try again."
            } finally {
                busy = false
            }
        }
    }

    fun signIn() = attempt {
        if (userId.isBlank() || password.isEmpty()) {
            error = "Enter your User ID (or email) and password."
            return@attempt
        }
        when (val result = AuthRepository.startLogin(userId.trim(), password)) {
            is LoginStart.SignedIn -> result.user?.let(onSignedIn) ?: run { error = INACTIVE }
            is LoginStart.CodeSent -> {
                challenge = result.challenge
                code = ""
                notice = "We emailed a 6-digit code to ${result.challenge.maskedEmail}. It's needed during office hours (9 AM to 6 PM)."
                resendIn = result.challenge.resendAfterSeconds
                step = Step.Code
            }
        }
    }

    fun verify() = attempt {
        val current = challenge ?: return@attempt
        val digits = code.filter(Char::isDigit)
        if (digits.length != 6) {
            error = "Enter the 6-digit code from the email."
            return@attempt
        }
        val user = AuthRepository.completeLogin(current, digits)
        if (user != null) onSignedIn(user) else error = INACTIVE
    }

    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
            Text("Vedant Invest & Insure", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                when (step) {
                    Step.Password -> "Sign in to continue"
                    Step.Code -> "Enter the sign-in code"
                    Step.Forgot -> "Reset your password"
                    Step.Reset -> "Choose a new password"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (notice != null && step != Step.Password) {
                Text(notice!!, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            ErrorText(error)

            when (step) {
                Step.Password -> {
                    Field("User ID or email", userId, { userId = it }, keyboardType = KeyboardType.Email)
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPassword) "Hide password" else "Show password")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { signIn() }),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton("Sign in", busy) { signIn() }
                    TextButton(onClick = {
                        error = null
                        notice = null
                        step = Step.Forgot
                    }) { Text("Forgot password?") }
                }

                Step.Code -> {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(6) },
                        label = { Text("6-digit code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { verify() }),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton("Verify and sign in", busy) { verify() }
                    TextButton(onClick = { signIn() }, enabled = resendIn == 0 && !busy) {
                        Text(if (resendIn > 0) "Send a new code in ${resendIn}s" else "Send a new code")
                    }
                    TextButton(onClick = {
                        step = Step.Password
                        error = null
                    }) { Text("Use a different account") }
                }

                Step.Forgot -> {
                    Field("User ID or email", userId, { userId = it }, keyboardType = KeyboardType.Email)
                    PrimaryButton("Email me a reset code", busy) {
                        attempt {
                            if (userId.isBlank()) {
                                error = "Enter your User ID or email."
                                return@attempt
                            }
                            AuthRepository.requestPasswordReset(userId.trim())
                            notice = "If that account exists, a reset code has been emailed to it."
                            code = ""
                            step = Step.Reset
                        }
                    }
                    TextButton(onClick = { step = Step.Password; error = null }) { Text("Back to sign in") }
                }

                Step.Reset -> {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(6) },
                        label = { Text("6-digit code from the email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = { Text("New password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton("Set new password", busy) {
                        attempt {
                            AuthRepository.resetPassword(userId.trim(), code, newPassword)
                            notice = "Password changed. Sign in with your new password."
                            password = ""
                            newPassword = ""
                            step = Step.Password
                        }
                    }
                    TextButton(onClick = { step = Step.Password; error = null }) { Text("Back to sign in") }
                }
            }
            if (step == Step.Password && notice != null) {
                Text(notice!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun PrimaryButton(label: String, busy: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = !busy, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth().height(52.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text(label)
    }
}
