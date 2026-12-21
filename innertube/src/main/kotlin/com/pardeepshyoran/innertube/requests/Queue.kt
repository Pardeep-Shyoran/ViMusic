package com.pardeepshyoran.innertube.requests

import com.pardeepshyoran.innertube.Innertube
import com.pardeepshyoran.innertube.models.GetQueueResponse
import com.pardeepshyoran.innertube.models.bodies.QueueBody
import com.pardeepshyoran.innertube.utils.from
import com.pardeepshyoran.innertube.utils.runCatchingNonCancellable

suspend fun Innertube.queue(body: QueueBody) = runCatchingNonCancellable {
    val response = post<QueueBody, GetQueueResponse>(
        pathOrUrl = queue,
        body = body,
        mask = "queueDatas.content.$playlistPanelVideoRendererMask",
    )

    response
        .queueDatas
        ?.mapNotNull { queueData ->
            queueData
                .content
                ?.playlistPanelVideoRenderer
                ?.let(Innertube.SongItem::from)
        }
}

suspend fun Innertube.song(videoId: String): Result<Innertube.SongItem?>? =
    queue(QueueBody(videoIds = listOf(videoId)))?.map { it?.firstOrNull() }
