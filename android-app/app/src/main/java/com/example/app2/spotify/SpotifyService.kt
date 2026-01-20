package com.example.app2.spotify

import retrofit2.Call
import retrofit2.http.*

interface SpotifyService {

    // Get Access Token
    @FormUrlEncoded
    @POST
    fun getAccessToken(
        @Url url: String,
        @Header("Authorization") authHeader: String,
        @Field("grant_type") grantType: String = "client_credentials"
    ): Call<TokenResponse>

    // Get Audio Features
    @GET
    fun getAudioFeatures(
        @Url url: String,
        @Header("Authorization") authHeader: String
    ): Call<AudioFeatures>

    // Get Artist
    @GET("v1/artists/{id}")
    fun getArtist(
        @Path("id") artistId: String,
        @Header("Authorization") authHeader: String
    ): Call<Artist>
}
