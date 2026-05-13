package com.repocare.app.core.network;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.POST;

public interface RepoCareApiService {
    @GET("api/health")
    Call<ApiResult<String>> getHealth();

    @POST("api/reports/analyze")
    Call<ApiResult<Object>> analyzeReport();
}
