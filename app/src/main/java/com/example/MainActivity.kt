package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.firebase.AlbumRepository
import com.example.data.model.UiState
import com.example.ui.screens.AddEditItemScreen
import com.example.ui.screens.AlbumDetailScreen
import com.example.ui.screens.AlbumsListScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.AlbumBajasTheme
import com.example.ui.viewmodel.AlbumDetailViewModel
import com.example.ui.viewmodel.AlbumsListViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AlbumBajasTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedNavGraph(
                currentUserId = user.uid,
                userEmail = user.email
            )
        }
    }
}

@Composable
private fun AuthenticatedNavGraph(
    currentUserId: String,
    userEmail: String?
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "albums"
    ) {
        composable("albums") {
            val listViewModel: AlbumsListViewModel = viewModel(
                key = "${currentUserId}_albums",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        AlbumsListViewModel(AlbumRepository(db), currentUserId)
                    }
                }
            )
            AlbumsListScreen(
                viewModel = listViewModel,
                userEmail = userEmail,
                onOpenAlbum = { albumId ->
                    navController.navigate("album/$albumId")
                },
                onSignedOut = { }
            )
        }

        composable(
            route = "album/{albumId}",
            arguments = listOf(navArgument("albumId") { type = NavType.StringType })
        ) { backStackEntry ->
            val albumId = backStackEntry.arguments?.getString("albumId").orEmpty()
            val detailViewModel: AlbumDetailViewModel = viewModel(
                key = "${currentUserId}_album_$albumId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        AlbumDetailViewModel(AlbumRepository(db), currentUserId, albumId)
                    }
                }
            )
            AlbumDetailScreen(
                viewModel = detailViewModel,
                onBack = { navController.popBackStack() },
                onAddItem = { nextOrder, count ->
                    navController.navigate("album/$albumId/item?itemId=&nextOrder=$nextOrder&count=$count")
                },
                onEditItem = { item ->
                    navController.navigate(
                        "album/$albumId/item?itemId=${item.id}&nextOrder=${item.orderIndex}&count=0"
                    )
                }
            )
        }

        composable(
            route = "album/{albumId}/item?itemId={itemId}&nextOrder={nextOrder}&count={count}",
            arguments = listOf(
                navArgument("albumId") { type = NavType.StringType },
                navArgument("itemId") { type = NavType.StringType; defaultValue = "" },
                navArgument("nextOrder") { type = NavType.LongType; defaultValue = 1L },
                navArgument("count") { type = NavType.LongType; defaultValue = 0L }
            )
        ) { backStackEntry ->
            val albumId = backStackEntry.arguments?.getString("albumId").orEmpty()
            val itemId = backStackEntry.arguments?.getString("itemId").orEmpty()
            val nextOrder = backStackEntry.arguments?.getLong("nextOrder") ?: 1L
            val countArg = backStackEntry.arguments?.getLong("count") ?: 0L

            val detailViewModel: AlbumDetailViewModel = viewModel(
                key = "${currentUserId}_album_$albumId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        AlbumDetailViewModel(AlbumRepository(db), currentUserId, albumId)
                    }
                }
            )
            val itemsState by detailViewModel.itemsState.collectAsStateWithLifecycle()
            val itemsList = (itemsState as? UiState.Success)?.data.orEmpty()
            val editingItem = if (itemId.isNotBlank()) itemsList.firstOrNull { it.id == itemId } else null

            AddEditItemScreen(
                viewModel = detailViewModel,
                editingItem = editingItem,
                initialOrderIndex = editingItem?.orderIndex ?: nextOrder,
                currentItemsCount = itemsList.size.toLong().coerceAtLeast(countArg),
                onBack = { navController.popBackStack() }
            )
        }
    }
}
