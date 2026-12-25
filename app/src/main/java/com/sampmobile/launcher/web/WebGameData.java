package com.sampmobile.launcher.web;

import android.content.Context;
import com.sampmobile.launcher.utils.GameDataVerifier;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only report from the existing verifier; no file access API for JS. */
final class WebGameData {
    static JSONObject report(Context context, JSONObject args) throws Exception {
        String edition=args.optString("edition","LITE");
        if(!"LITE".equals(edition)&&!"FULL".equals(edition))throw new IllegalArgumentException("edition");
        GameDataVerifier.Report r=GameDataVerifier.verify(context,GameDataVerifier.Edition.valueOf(edition));
        JSONObject out=new JSONObject();
        out.put("edition",r.edition.name());
        out.put("ok",r.okCount);out.put("missing",r.missingCount);out.put("invalid",r.invalidCount);
        out.put("skipped",r.skippedCount);out.put("coreReady",r.coreReady);
        out.put("size",GameDataVerifier.formatBytes(r.totalDataBytes));
        out.put("free",GameDataVerifier.formatBytes(r.freeSpaceBytes));
        out.put("fullAudio",r.hasFullAudio);
        JSONArray items=new JSONArray();
        for(GameDataVerifier.FileCheckItem item:r.items){
            JSONObject row=new JSONObject();
            row.put("path",item.path);row.put("label",item.label);row.put("status",item.status.name());
            row.put("size",GameDataVerifier.formatBytes(item.bytes));items.put(row);
        }
        out.put("items",items);return out;
    }
}
