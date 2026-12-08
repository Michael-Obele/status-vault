package com.michaelobele.statusvault

import com.getcapacitor.JSObject
import com.michaelobele.statusvault.state.FolderGrant
import com.michaelobele.statusvault.state.NotificationSettings
import org.json.JSONObject

fun FolderGrant.toJs(): JSObject = JSObject()
    .put("uri", uri)
    .put("flavor", flavor)
    .put("displayPath", displayPath)
    .put("grantedAt", grantedAt)
    .put("lastScanAt", lastScanAt ?: JSONObject.NULL)

fun NotificationSettings.toJs(): JSObject = JSObject()
    .put("enabled", enabled)
    .put("mode", mode)
    .put("onlyAfterSeen", onlyAfterSeen)
    .put("intervalMinutes", intervalMinutes)
    .put(
        "quietHours",
        JSObject()
            .put("enabled", quietHours.enabled)
            .put("start", quietHours.start)
            .put("end", quietHours.end)
    )
