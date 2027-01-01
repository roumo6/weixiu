package com.weixiu.record;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 本地存储：把记录以 JSON 文本存进 SharedPreferences，卸载前一直存在 */
public class Store {

    private static final String SP = "weixiu_store";
    private static final String KEY_RECORDS = "records";
    private static final String KEY_TRASH = "trash";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(SP, Context.MODE_PRIVATE);
    }

    /** 读取记录列表；inTrash=true 读回收站 */
    public static List<Record> load(Context c, boolean inTrash) {
        List<Record> out = new ArrayList<>();
        String key = inTrash ? KEY_TRASH : KEY_RECORDS;
        String json = sp(c).getString(key, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(Record.fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 保存记录列表 */
    public static void save(Context c, boolean inTrash, List<Record> list) {
        String key = inTrash ? KEY_TRASH : KEY_RECORDS;
        JSONArray arr = new JSONArray();
        for (Record r : list) {
            try {
                arr.put(r.toJson());
            } catch (Exception ignored) {
            }
        }
        sp(c).edit().putString(key, arr.toString()).apply();
    }

    /** 备份文件完整内容（含记录 + 回收站），与旧版网页版格式一致 */
    public static String buildBackup(Context c) throws Exception {
        return buildBackup(c, "");
    }

    /** 带上传者名字的版本：云端每个文件都写明是谁的手机传的 */
    public static String buildBackup(Context c, String owner) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "维护记录");
        root.put("version", 2);
        if (owner != null && owner.length() > 0) root.put("owner", owner);
        root.put("backupTime", System.currentTimeMillis());
        JSONArray recs = new JSONArray();
        for (Record r : load(c, false)) recs.put(r.toJson());
        root.put("records", recs);
        JSONArray tr = new JSONArray();
        for (Record r : load(c, true)) tr.put(r.toJson());
        root.put("trash", tr);
        return root.toString(2);
    }
}
