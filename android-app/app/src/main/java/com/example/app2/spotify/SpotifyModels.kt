package com.example.app2.spotify

import com.google.gson.annotations.SerializedName

// 1. Token Response
data class TokenResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    @SerializedName("expires_in") val expiresIn: Int
)

// 2. Audio Features
data class AudioFeatures(
    @SerializedName("danceability") val danceability: Float,
    @SerializedName("energy") val energy: Float,     // Energy (0.0 - 1.0)
    @SerializedName("valence") val valence: Float,   // Valence (0.0 - 1.0)
    @SerializedName("tempo") val tempo: Float
)

// 3. Artist
data class Artist(
    @SerializedName("genres") val genres: List<String>,
    @SerializedName("name") val name: String
)
