package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.PokerRepository
import com.example.ui.ClubTab
import com.example.ui.FairnessLedgerScreen
import com.example.ui.LobbyScreen
import com.example.ui.PokerTableScreen
import com.example.ui.PokerViewModel
import com.example.ui.RewardsProfileScreen
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoyalFeltTheme
import com.example.ui.theme.SurfaceCard
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RoyalFeltTheme {
                AppNavigation()
            }
        }
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedClubRoot(
                currentUserId = user.uid,
                displayName = user.displayName ?: user.email?.substringBefore("@") ?: "Club Member",
                userEmail = user.email
            )
        }
    }
}

@Composable
private fun AuthenticatedClubRoot(
    currentUserId: String,
    displayName: String,
    userEmail: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PokerViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                PokerViewModel(
                    repository = PokerRepository(db),
                    currentUserId = currentUserId,
                    currentDisplayName = displayName
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val handRecordsState by viewModel.handRecordsState.collectAsStateWithLifecycle()
    val tournamentsState by viewModel.tournamentsState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val activeTable by viewModel.activeTable.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val currentTable = activeTable
    if (currentTable != null) {
        PokerTableScreen(
            table = currentTable,
            onAction = viewModel::onHumanAction,
            onDealNextHand = viewModel::dealNextHand,
            onLeaveTable = viewModel::leaveTable
        )
        return
    }

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = SurfaceCard) {
                NavigationBarItem(
                    selected = selectedTab == ClubTab.LOBBY,
                    onClick = { viewModel.selectTab(ClubTab.LOBBY) },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == ClubTab.LOBBY) Icons.Filled.Casino else Icons.Outlined.Casino,
                            contentDescription = stringResource(R.string.nav_lobby)
                        )
                    },
                    label = { Text(stringResource(R.string.nav_lobby)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ChampagneGold,
                        selectedTextColor = ChampagneGold,
                        indicatorColor = ChampagneGold.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.testTag("nav_lobby_item")
                )
                NavigationBarItem(
                    selected = selectedTab == ClubTab.AUDIT,
                    onClick = { viewModel.selectTab(ClubTab.AUDIT) },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == ClubTab.AUDIT) Icons.Filled.Shield else Icons.Outlined.Shield,
                            contentDescription = stringResource(R.string.nav_fairness)
                        )
                    },
                    label = { Text(stringResource(R.string.nav_fairness)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ChampagneGold,
                        selectedTextColor = ChampagneGold,
                        indicatorColor = ChampagneGold.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.testTag("nav_audit_item")
                )
                NavigationBarItem(
                    selected = selectedTab == ClubTab.PROFILE,
                    onClick = { viewModel.selectTab(ClubTab.PROFILE) },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == ClubTab.PROFILE) Icons.Filled.Person else Icons.Outlined.Person,
                            contentDescription = stringResource(R.string.nav_profile)
                        )
                    },
                    label = { Text(stringResource(R.string.nav_profile)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ChampagneGold,
                        selectedTextColor = ChampagneGold,
                        indicatorColor = ChampagneGold.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.testTag("nav_profile_item")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                ClubTab.LOBBY -> LobbyScreen(
                    profileState = profileState,
                    todayKey = viewModel.todayDateKey(),
                    onClaimDailyBonus = viewModel::claimDailyBonus,
                    onJoinTable = viewModel::joinTable,
                    onOpenAuditTab = { viewModel.selectTab(ClubTab.AUDIT) }
                )
                ClubTab.AUDIT -> FairnessLedgerScreen(
                    handRecordsState = handRecordsState,
                    tournamentsState = tournamentsState
                )
                ClubTab.PROFILE -> RewardsProfileScreen(
                    profileState = profileState,
                    userEmail = userEmail,
                    onSignOut = {
                        signOut(
                            credentialManager = credentialManager,
                            scope = scope
                        )
                    }
                )
            }
        }
    }
}
