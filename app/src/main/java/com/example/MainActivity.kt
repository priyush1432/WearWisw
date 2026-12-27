package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.AiStylistRepository
import com.example.data.OutfitSource
import com.example.data.PhotoStorageManager
import com.example.data.UiState
import com.example.data.WardrobeItem
import com.example.data.WardrobeRepository
import com.example.data.WeatherRepository
import com.example.data.configureAppCheck
import com.example.ui.WearWiseViewModel
import com.example.ui.components.AddItemSheet
import com.example.ui.components.ItemDetailSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OccasionsScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.screens.WardrobeScreen
import com.example.ui.theme.WearWiseTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

private enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME("Today", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    WARDROBE("Wardrobe", Icons.Filled.Checkroom, Icons.Outlined.Checkroom, "nav_wardrobe"),
    OCCASIONS("Occasions", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_occasions"),
    SAVED("Saved", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder, "nav_saved")
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // REQUIRED: Configure App Check with launch intent before setContent / ViewModels / Firebase calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            var isDarkTheme by rememberSaveable { mutableStateOf(true) }
            WearWiseTheme(darkTheme = isDarkTheme) {
                WearWiseRoot(
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = { isDarkTheme = !isDarkTheme }
                )
            }
        }
    }
}

@Composable
private fun WearWiseRoot(
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            WearWiseAuthenticatedApp(
                currentUserId = user.uid,
                displayName = user.displayName ?: "Member",
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WearWiseAuthenticatedApp(
    currentUserId: String,
    displayName: String,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val photoStorage = remember(context) { PhotoStorageManager(context.applicationContext) }

    val viewModel: WearWiseViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                WearWiseViewModel(
                    wardrobeRepository = WardrobeRepository(db),
                    aiRepository = AiStylistRepository(),
                    weatherRepository = WeatherRepository(app),
                    photoStorage = PhotoStorageManager(app),
                    currentUserId = currentUserId,
                    initialDisplayName = displayName
                )
            }
        }
    )

    val wardrobeUi by viewModel.wardrobeState.collectAsStateWithLifecycle()
    val outfitsUi by viewModel.outfitsState.collectAsStateWithLifecycle()
    val weather by viewModel.weatherState.collectAsStateWithLifecycle()
    val isLoadingWeather by viewModel.isLoadingWeather.collectAsStateWithLifecycle()
    val isStyling by viewModel.isStyling.collectAsStateWithLifecycle()
    val activeStylingLabel by viewModel.activeStylingLabel.collectAsStateWithLifecycle()
    val featuredOutfitId by viewModel.featuredOutfitId.collectAsStateWithLifecycle()
    val occasionOutfitId by viewModel.occasionOutfitId.collectAsStateWithLifecycle()
    val selectedOccasion by viewModel.selectedOccasion.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.analysisProgress.collectAsStateWithLifecycle()
    val pendingDrafts by viewModel.pendingDrafts.collectAsStateWithLifecycle()

    val wardrobe = (wardrobeUi as? UiState.Success)?.data.orEmpty()
    val outfits = (outfitsUi as? UiState.Success)?.data.orEmpty()
    val featuredOutfit = featuredOutfitId?.let { id -> outfits.firstOrNull { it.id == id } }
        ?: outfits.firstOrNull { it.sourceEnum == OutfitSource.TODAY || it.sourceEnum == OutfitSource.SURPRISE }
    val occasionOutfit = occasionOutfitId?.let { id -> outfits.firstOrNull { it.id == id } }
        ?: outfits.firstOrNull { it.sourceEnum == OutfitSource.OCCASION && it.occasionEnum == selectedOccasion }

    var currentTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<WardrobeItem?>(null) }
    var showCityDialog by rememberSaveable { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Sub-tab BackHandler returns cleanly to Home tab before exiting
    if (currentTab != AppTab.HOME) {
        BackHandler { currentTab = AppTab.HOME }
    }

    // Snackbar event stream
    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Surface Firestore stream errors without swallowing
    LaunchedEffect(wardrobeUi) {
        if (wardrobeUi is UiState.Error) {
            snackbarHostState.showSnackbar((wardrobeUi as UiState.Error).message)
        }
    }

    // Real Mobile Camera Launcher
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            showAddSheet = true
            viewModel.processUploadedPhotos(listOf(uri))
        }
    }

    val launchCamera: () -> Unit = {
        val (uri, _) = photoStorage.createCameraCaptureUri()
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.camera_permission_rationale))
            }
        }
    }

    val requestCameraWithPermission: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Zero-permission Android Photo Picker (single or multiple photos)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            showAddSheet = true
            viewModel.processUploadedPhotos(uris)
        }
    }

    val openGallery: () -> Unit = {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // Optional location permission for live weather
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.refreshWeatherFromGps()
            showCityDialog = false
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Enter a city name to update live weather.")
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "WEARWISE AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("theme_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                contentDescription = if (isDarkTheme) "Switch to light theme" else "Switch to dark theme",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { signOut(credentialManager, scope) },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = stringResource(R.string.sign_out),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            floatingActionButton = {
                if (currentTab == AppTab.WARDROBE || currentTab == AppTab.HOME) {
                    FloatingActionButton(
                        onClick = { showAddSheet = true },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_item_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add clothing item"
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 820.dp)
                    ) {
                        when (currentTab) {
                            AppTab.HOME -> HomeScreen(
                                displayName = displayName,
                                wardrobe = wardrobe,
                                outfits = outfits,
                                featuredOutfit = featuredOutfit,
                                weather = weather,
                                isLoadingWeather = isLoadingWeather,
                                isStyling = isStyling,
                                activeStylingLabel = activeStylingLabel,
                                onWeatherClick = { showCityDialog = true },
                                onGenerateToday = { viewModel.generateTodaysOutfit() },
                                onSurpriseMe = { viewModel.triggerSurpriseMe() },
                                onOpenCamera = requestCameraWithPermission,
                                onOpenGallery = openGallery,
                                onToggleFavorite = { viewModel.toggleOutfitFavorite(it) },
                                onMarkWorn = { viewModel.markOutfitWorn(it) },
                                onOpenWardrobe = { currentTab = AppTab.WARDROBE },
                                onOpenOccasions = { currentTab = AppTab.OCCASIONS }
                            )

                            AppTab.WARDROBE -> WardrobeScreen(
                                items = wardrobe,
                                selectedCategory = selectedCategory,
                                onSelectCategory = { viewModel.selectCategory(it) },
                                onItemClick = { editingItem = it },
                                onToggleFavorite = { viewModel.toggleItemFavorite(it) },
                                onOpenCamera = requestCameraWithPermission,
                                onOpenGallery = openGallery
                            )

                            AppTab.OCCASIONS -> OccasionsScreen(
                                wardrobe = wardrobe,
                                selectedOccasion = selectedOccasion,
                                occasionOutfit = occasionOutfit,
                                isStyling = isStyling,
                                activeStylingLabel = activeStylingLabel,
                                onSelectOccasion = { viewModel.selectOccasion(it) },
                                onGenerateForOccasion = { viewModel.generateOccasionOutfit(it) },
                                onToggleFavorite = { viewModel.toggleOutfitFavorite(it) },
                                onMarkWorn = { viewModel.markOutfitWorn(it) }
                            )

                            AppTab.SAVED -> SavedScreen(
                                outfits = outfits,
                                wardrobe = wardrobe,
                                onToggleFavorite = { viewModel.toggleOutfitFavorite(it) },
                                onMarkWorn = { viewModel.markOutfitWorn(it) },
                                onDeleteOutfit = { viewModel.deleteOutfit(it) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddItemSheet(
            analysisProgress = analysisProgress,
            pendingDrafts = pendingDrafts,
            onDismiss = {
                if (analysisProgress == null) showAddSheet = false
            },
            onCameraClick = requestCameraWithPermission,
            onGalleryClick = openGallery,
            onUpdateDraft = { viewModel.updateDraft(it) },
            onSaveDraft = { viewModel.saveDraft(it) },
            onSaveAll = {
                viewModel.saveAllDrafts()
                showAddSheet = false
            },
            onDiscardDraft = { viewModel.discardDraft(it) }
        )
    }

    editingItem?.let { item ->
        ItemDetailSheet(
            item = item,
            onDismiss = { editingItem = null },
            onSave = { name, category, color, style, season, occasions, description ->
                viewModel.updateWardrobeItem(
                    itemId = item.id,
                    name = name,
                    category = category,
                    color = color,
                    style = style,
                    season = season,
                    occasions = occasions,
                    description = description
                )
                editingItem = null
            },
            onToggleFavorite = {
                viewModel.toggleItemFavorite(item)
                editingItem = item.copy(favorite = !item.favorite)
            },
            onDelete = {
                viewModel.deleteWardrobeItem(item)
                editingItem = null
            }
        )
    }

    if (showCityDialog) {
        var cityInput by remember(weather?.city) { mutableStateOf(weather?.city ?: "New York") }
        AlertDialog(
            onDismissRequest = { showCityDialog = false },
            title = { Text(stringResource(R.string.weather_city_title), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = cityInput,
                        onValueChange = { cityInput = it.take(80) },
                        label = { Text("City") },
                        placeholder = { Text(stringResource(R.string.city_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("weather_city_input")
                    )
                    TextButton(
                        onClick = {
                            val hasLoc = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasLoc) {
                                viewModel.refreshWeatherFromGps()
                                showCityDialog = false
                            } else {
                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("  Use Current Location", style = MaterialTheme.typography.labelLarge)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.refreshWeatherForCity(cityInput, persistCity = true)
                        showCityDialog = false
                    },
                    modifier = Modifier.testTag("weather_city_save_button")
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCityDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
