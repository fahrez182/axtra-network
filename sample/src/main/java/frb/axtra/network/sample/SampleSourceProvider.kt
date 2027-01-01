    private fun baseUrl(): String {
        val key = settings.server?.trim().orEmpty()
        if (key.isEmpty()) throw IOException("Enter Muzo API key (muzo_live_...) in plugin settings first")
        return if (key.startsWith("http")) key.removeSuffix("/manifest.json").removeSuffix("/")
        else "https://data.kouzu.in/addon/$key"
    }

    override suspend fun search(query: String, kind: NetKind): List<NetResult> {
        if (query.isBlank() || kind == NetKind.PLAYLISTS) return emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val targetUrl = "${baseUrl()}/search?q=$encoded"
        val body = httpGet(targetUrl)
        
        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw IOException("Bukan JSON valid dari $targetUrl -> ${body.take(120)}")
        }
        
        if (json.has("error")) throw IOException(json.getString("error"))

        val tracks = json.optJSONArray("tracks")
            ?: throw IOException("Key 'tracks' tidak ada di balasan server: ${body.take(120)}")
            
        val results = mutableListOf<NetResult>()
        for (i in 0 until tracks.length()) {
            val t = tracks.getJSONObject(i)
            val id = t.optString("id").takeIf { it.isNotBlank() } ?: continue
            val title = t.optString("title", "Unknown")
            val artist = t.optString("artist").ifBlank { null }
            val album = t.optString("album").ifBlank { null }
            val durationMs = t.optLong("duration", 0L) * 1000L
            val art = t.optString("artworkURL").ifBlank { null }

            results.add(
                NetResult.Song(
                    NetTrack(
                        uri = NetUris.of(SCHEME, id),
                        title = title,
                        artist = artist,
                        durationMs = durationMs,
                        thumbnail = art,
                        album = album
                    )
                )
            )
        }
        return results
    }
