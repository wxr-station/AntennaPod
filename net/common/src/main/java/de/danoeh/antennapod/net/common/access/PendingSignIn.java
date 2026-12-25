package de.danoeh.antennapod.net.common.access;

import androidx.annotation.NonNull;
import org.json.JSONException;
import org.json.JSONObject;

class PendingSignIn {
    final String origin;
    final String clientId;
    final String verifier;
    final String state;

    PendingSignIn(@NonNull String origin, @NonNull String clientId, @NonNull String verifier, @NonNull String state) {
        this.origin = origin;
        this.clientId = clientId;
        this.verifier = verifier;
        this.state = state;
    }

    JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("origin", origin)
                .put("clientId", clientId)
                .put("verifier", verifier)
                .put("state", state);
    }

    static PendingSignIn fromJson(JSONObject json) throws JSONException {
        return new PendingSignIn(json.getString("origin"), json.getString("clientId"),
                json.getString("verifier"), json.getString("state"));
    }
}
