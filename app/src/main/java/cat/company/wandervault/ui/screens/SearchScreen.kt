package cat.company.wandervault.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cat.company.wandervault.R
import cat.company.wandervault.domain.model.Trip
import cat.company.wandervault.domain.model.TripDocument
import cat.company.wandervault.domain.model.TripSearchResults
import cat.company.wandervault.ui.theme.WanderVaultTheme
import org.koin.androidx.compose.koinViewModel

/** Search across all trips, archived ones included, and their documents. */
@Composable
fun SearchScreen(
    onNavigateUp: () -> Unit,
    onTripClick: (Int) -> Unit,
    onDocumentClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    SearchContent(
        query = query,
        results = results,
        onQueryChange = viewModel::onQueryChange,
        onNavigateUp = onNavigateUp,
        onTripClick = onTripClick,
        onDocumentClick = onDocumentClick,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchContent(
    query: String,
    results: TripSearchResults?,
    modifier: Modifier = Modifier,
    onQueryChange: (String) -> Unit = {},
    onNavigateUp: () -> Unit = {},
    onTripClick: (Int) -> Unit = {},
    onDocumentClick: (Int) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { SearchField(query = query, onQueryChange = onQueryChange) },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_navigate_up),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding,
        ) {
            when {
                query.isBlank() -> item {
                    EmptyState(
                        icon = Icons.Outlined.Search,
                        title = stringResource(R.string.search_start_title),
                        message = stringResource(R.string.search_start_message),
                        modifier = Modifier.fillParentMaxHeight(0.7f),
                    )
                }
                // Loading takes a moment at most, so nothing is shown meanwhile.
                results == null -> Unit
                results.isEmpty -> item {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.search_empty_title),
                        message = stringResource(R.string.search_empty_message, query.trim()),
                        modifier = Modifier.fillParentMaxHeight(0.7f),
                    )
                }
                else -> searchResults(results, onTripClick, onDocumentClick)
            }
        }
    }
}

private fun LazyListScope.searchResults(
    results: TripSearchResults,
    onTripClick: (Int) -> Unit,
    onDocumentClick: (Int) -> Unit,
) {
    if (results.trips.isNotEmpty()) {
        item(key = "trips") { SearchSectionTitle(stringResource(R.string.search_section_trips)) }
        items(results.trips, key = { "trip-${it.id}" }) { trip ->
            SearchResultRow(
                icon = Icons.Outlined.Luggage,
                title = trip.title,
                onClick = { onTripClick(trip.id) },
                overline = if (trip.isArchived) stringResource(R.string.home_filter_archived) else null,
                supportingContent = if (trip.startDate != null) {
                    { TripDateLine(trip) }
                } else {
                    null
                },
            )
        }
    }
    if (results.documents.isNotEmpty()) {
        item(key = "documents") { SearchSectionTitle(stringResource(R.string.trip_detail_tab_documents)) }
        items(results.documents, key = { "document-${it.document.id}" }) { match ->
            SearchResultRow(
                icon = Icons.AutoMirrored.Outlined.InsertDriveFile,
                title = match.document.name,
                onClick = { onDocumentClick(match.document.id) },
                supportingContent = { Text(match.tripTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Only when the screen is first opened, so the keyboard stays closed on return from a result.
    var hasRequestedFocus by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasRequestedFocus) {
            hasRequestedFocus = true
            focusRequester.requestFocus()
        }
    }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.timezone_search_clear))
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
    )
}

@Composable
private fun SearchSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SearchResultRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    overline: String? = null,
    supportingContent: (@Composable () -> Unit)? = null,
) {
    ListItem(
        overlineContent = overline?.let { { Text(it) } },
        supportingContent = supportingContent,
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Preview(showBackground = true)
@Composable
private fun SearchResultsPreview() {
    WanderVaultTheme {
        SearchContent(
            query = "rome",
            results = TripSearchResults(
                trips = listOf(Trip(1, "Rome and Florence"), Trip(2, "Rome 2019", isArchived = true)),
                documents = listOf(
                    TripSearchResults.DocumentMatch(
                        TripDocument(1, 1, name = "Flight to Rome.pdf", uri = "", mimeType = "application/pdf"),
                        "Rome and Florence",
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SearchEmptyPreview() {
    WanderVaultTheme { SearchContent(query = "atlantis", results = TripSearchResults()) }
}
