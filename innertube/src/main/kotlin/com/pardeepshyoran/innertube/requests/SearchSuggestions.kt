package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.SearchSuggestionsResponse
import com.pardeepshyoran.innertube.models.bodies.SearchSuggestionsBody
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.searchSuggestions(body: SearchSuggestionsBody) = runCatchingNonCancellable {
    val response = post<SearchSuggestionsBody, SearchSuggestionsResponse>(
        pathOrUrl = searchSuggestions,
        body = body,
        mask = "contents.searchSuggestionsSectionRenderer.contents.searchSuggestionRenderer.navigationEndpoint.searchEndpoint.query",
    )

    response
        .contents
        ?.firstOrNull()
        ?.searchSuggestionsSectionRenderer
        ?.contents
        ?.mapNotNull { content ->
            content
                .searchSuggestionRenderer
                ?.navigationEndpoint
                ?.searchEndpoint
                ?.query
        }
}
