package de.danoeh.antennapod.net.common.access;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import org.json.JSONException;
import org.json.JSONObject;

class AccessGrant {
    final String clientId;
    final String accessToken;
    @Nullable final String refreshToken;
    final long expiresAt;

    AccessGrant(@NonNull String clientId, @NonNull String accessToken, @Nullable String refreshToken,
                long expiresAt) {
        this.clientId = clientId;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiresAt = expiresAt;
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("clientId", clientId)
                .put("accessToken", accessToken)
                .putOpt("refreshToken", refreshToken)
                .put("expiresAt", expiresAt);
    }

    static AccessGrant fromJson(JSONObject json) throws JSONException {
        return new AccessGrant(json.getString("clientId"), json.getString("accessToken"),
                json.has("refreshToken") ? json.getString("refreshToken") : null, json.getLong("expiresAt"));
    }
}
