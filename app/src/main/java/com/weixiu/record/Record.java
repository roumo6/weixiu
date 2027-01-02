package com.weixiu.record;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 一条客户记录（一份数据） */
public class Record {

    public long id;                             // 唯一标识
    public String account = "";                 // 宽带账号（选填）
    public List<String> phones = new ArrayList<>();   // 联系手机号（可多个）
    public String village = "";                 // 村庄/地址
    public long time;                           // 最近一次上门时间
    public int visits = 1;                      // 累计上门次数
    public List<Long> history = new ArrayList<>();    // 每次上门的时间
    public long delTime;                        // 删除时间（只有回收站里的记录才有）
    public long updTime;                        // 最后一次改动时间（改号码/地址/上门都算），同步时靠它判断谁新
    /** 这条记录来自谁（只有拉来的同事记录才有，不写进自己的备份） */
    public String owner = "";

    public Record() {
    }

    public Record(String account, List<String> phones, String village) {
        this.id = System.currentTimeMillis();
        this.account = account == null ? "" : account;
        this.phones = phones == null ? new ArrayList<>() : phones;
        this.village = village == null ? "" : village;
        this.time = System.currentTimeMillis();
        this.visits = 1;
        this.history.add(this.time);
        this.updTime = this.time;
    }

    /** 这条记录涉及的全部号码（账号 + 手机号），用来查重和复制 */
    public List<String> allNumbers() {
        List<String> out = new ArrayList<>();
        if (account != null && account.length() > 0) out.add(account);
        for (String p : phones) {
            if (p != null && p.length() > 0 && !out.contains(p)) out.add(p);
        }
        return out;
    }

    /** 转成 JSON，用于本地保存和导出备份 */
    public JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("account", account);
        JSONArray ps = new JSONArray();
        for (String p : phones) ps.put(p);
        o.put("contacts", ps);
        o.put("village", village);
        o.put("time", time);
        o.put("visits", visits);
        JSONArray hs = new JSONArray();
        for (Long t : history) hs.put(t);
        o.put("history", hs);
        if (delTime > 0) o.put("delTime", delTime);
        if (updTime > 0) o.put("updTime", updTime);
        return o;
    }

    /** 从 JSON 还原（兼容旧版网页版导出的备份格式） */
    public static Record fromJson(JSONObject o) {
        Record r = new Record();
        r.id = o.optLong("id", System.currentTimeMillis());
        r.account = o.optString("account", "");
        r.phones = new ArrayList<>();
        JSONArray ps = o.optJSONArray("contacts");
        if (ps != null) {
            for (int i = 0; i < ps.length(); i++) {
                String p = ps.optString(i, "");
                if (p.length() > 0) r.phones.add(p);
            }
        }
        if (r.phones.isEmpty()) {
            String old = o.optString("contact", "");
            if (old.length() > 0) r.phones.add(old);
        }
        r.village = o.optString("village", "");
        r.time = o.optLong("time", System.currentTimeMillis());
        r.visits = o.optInt("visits", 1);
        r.history = new ArrayList<>();
        JSONArray hs = o.optJSONArray("history");
        if (hs != null) {
            for (int i = 0; i < hs.length(); i++) r.history.add(hs.optLong(i));
        }
        if (r.history.isEmpty()) r.history.add(r.time);
        r.delTime = o.optLong("delTime", 0);
        r.updTime = o.optLong("updTime", 0);
        return r;
    }
}
