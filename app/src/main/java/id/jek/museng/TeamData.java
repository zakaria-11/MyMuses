package id.jek.museng;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Local team workspace: rooms/divisions, room messages, polls,
 * approval cards, content stock board, and a skill library.
 * Messages are relayed to member Muse accounts through the normal
 * broadcast queue; the room itself is stored on-device.
 */
public final class TeamData {

    public static final class Room {
        public String id;
        public String name;
        public String division = "";
        public final List<String> memberIds = new ArrayList<>();
    }

    public static final class Message {
        public String id;
        public String roomId;
        public String author;
        public String text;
        public long ts;
    }

    public static final class Poll {
        public String id;
        public String roomId;
        public String question;
        public final List<String> options = new ArrayList<>();
        public final Map<String, Integer> votes = new HashMap<>(); // voter -> option idx
        public long ts;

        public int votesFor(int idx) {
            int n = 0;
            for (int v : votes.values()) if (v == idx) n++;
            return n;
        }
    }

    public static final class Approval {
        public String id;
        public String title;
        public String detail = "";
        public String accountId = "";
        public String status = "menunggu"; // menunggu | disetujui | ditolak
        public long ts;
    }

    public static final class Stock {
        public String id;
        public String title;
        public String status = "menunggu"; // menunggu | acc | tayang
        public String accountId = "";
        public long ts;
    }

    public static final class Skill {
        public String id;
        public String title;
        public String body;
        public String category = "";
    }

    private final SharedPreferences prefs;
    public final List<Room> rooms = new ArrayList<>();
    public final List<Message> messages = new ArrayList<>();
    public final List<Poll> polls = new ArrayList<>();
    public final List<Approval> approvals = new ArrayList<>();
    public final List<Stock> stock = new ArrayList<>();
    public final List<Skill> skills = new ArrayList<>();

    public TeamData(Context ctx) {
        prefs = ctx.getSharedPreferences("museng_team", Context.MODE_PRIVATE);
        load();
        if (rooms.isEmpty()) {
            Room main = new Room();
            main.id = "main";
            main.name = "Muse Talk";
            main.division = "Semua akun";
            rooms.add(main);
            save();
        }
    }

    public Room roomById(String id) {
        for (Room r : rooms) if (r.id.equals(id)) return r;
        return rooms.isEmpty() ? null : rooms.get(0);
    }

    public List<Message> messagesIn(String roomId) {
        List<Message> out = new ArrayList<>();
        for (Message m : messages) if (m.roomId.equals(roomId)) out.add(m);
        return out;
    }

    public void addMessage(String roomId, String author, String text) {
        Message m = new Message();
        m.id = UUID.randomUUID().toString();
        m.roomId = roomId;
        m.author = author;
        m.text = text;
        m.ts = System.currentTimeMillis();
        messages.add(m);
        // Keep the local log bounded.
        while (messages.size() > 500) messages.remove(0);
        save();
    }

    private void load() {
        try {
            JSONArray arr = new JSONArray(prefs.getString("rooms", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Room r = new Room();
                r.id = o.optString("id", UUID.randomUUID().toString());
                r.name = o.optString("name", "Ruangan");
                r.division = o.optString("division", "");
                JSONArray members = o.optJSONArray("members");
                if (members != null) {
                    for (int j = 0; j < members.length(); j++) {
                        r.memberIds.add(members.optString(j));
                    }
                }
                rooms.add(r);
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("messages", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Message m = new Message();
                m.id = o.optString("id", UUID.randomUUID().toString());
                m.roomId = o.optString("roomId", "main");
                m.author = o.optString("author", "Saya");
                m.text = o.optString("text", "");
                m.ts = o.optLong("ts", 0);
                messages.add(m);
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("polls", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Poll p = new Poll();
                p.id = o.optString("id", UUID.randomUUID().toString());
                p.roomId = o.optString("roomId", "main");
                p.question = o.optString("question", "");
                p.ts = o.optLong("ts", 0);
                JSONArray opts = o.optJSONArray("options");
                if (opts != null) {
                    for (int j = 0; j < opts.length(); j++) p.options.add(opts.optString(j));
                }
                JSONObject votes = o.optJSONObject("votes");
                if (votes != null) {
                    java.util.Iterator<String> keys = votes.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        p.votes.put(k, votes.optInt(k, 0));
                    }
                }
                polls.add(p);
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("approvals", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Approval a = new Approval();
                a.id = o.optString("id", UUID.randomUUID().toString());
                a.title = o.optString("title", "");
                a.detail = o.optString("detail", "");
                a.accountId = o.optString("accountId", "");
                a.status = o.optString("status", "menunggu");
                a.ts = o.optLong("ts", 0);
                approvals.add(a);
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("stock", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Stock s = new Stock();
                s.id = o.optString("id", UUID.randomUUID().toString());
                s.title = o.optString("title", "");
                s.status = o.optString("status", "menunggu");
                s.accountId = o.optString("accountId", "");
                s.ts = o.optLong("ts", 0);
                stock.add(s);
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("skills", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Skill s = new Skill();
                s.id = o.optString("id", UUID.randomUUID().toString());
                s.title = o.optString("title", "");
                s.body = o.optString("body", "");
                s.category = o.optString("category", "");
                skills.add(s);
            }
        } catch (Exception ignored) { }
    }

    public String exportJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("rooms", new JSONArray(prefs.getString("rooms", "[]")));
        root.put("messages", new JSONArray(prefs.getString("messages", "[]")));
        root.put("polls", new JSONArray(prefs.getString("polls", "[]")));
        root.put("approvals", new JSONArray(prefs.getString("approvals", "[]")));
        root.put("stock", new JSONArray(prefs.getString("stock", "[]")));
        root.put("skills", new JSONArray(prefs.getString("skills", "[]")));
        return root.toString();
    }

    public void importJson(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        SharedPreferences.Editor e = prefs.edit();
        String[] keys = {"rooms", "messages", "polls", "approvals", "stock", "skills"};
        for (String key : keys) {
            JSONArray arr = root.optJSONArray(key);
            if (arr != null) e.putString(key, arr.toString());
        }
        e.apply();
        rooms.clear(); messages.clear(); polls.clear();
        approvals.clear(); stock.clear(); skills.clear();
        load();
        if (rooms.isEmpty()) {
            Room main = new Room();
            main.id = "main";
            main.name = "Muse Talk";
            main.division = "Semua akun";
            rooms.add(main);
            save();
        }
    }

    public void save() {
        try {
            JSONArray roomsArr = new JSONArray();
            for (Room r : rooms) {
                JSONObject o = new JSONObject();
                o.put("id", r.id); o.put("name", r.name); o.put("division", r.division);
                JSONArray members = new JSONArray();
                for (String id : r.memberIds) members.put(id);
                o.put("members", members);
                roomsArr.put(o);
            }
            JSONArray msgArr = new JSONArray();
            for (Message m : messages) {
                JSONObject o = new JSONObject();
                o.put("id", m.id); o.put("roomId", m.roomId);
                o.put("author", m.author); o.put("text", m.text); o.put("ts", m.ts);
                msgArr.put(o);
            }
            JSONArray pollArr = new JSONArray();
            for (Poll p : polls) {
                JSONObject o = new JSONObject();
                o.put("id", p.id); o.put("roomId", p.roomId);
                o.put("question", p.question); o.put("ts", p.ts);
                JSONArray opts = new JSONArray();
                for (String opt : p.options) opts.put(opt);
                o.put("options", opts);
                JSONObject votes = new JSONObject();
                for (Map.Entry<String, Integer> e : p.votes.entrySet()) {
                    votes.put(e.getKey(), e.getValue());
                }
                o.put("votes", votes);
                pollArr.put(o);
            }
            JSONArray apprArr = new JSONArray();
            for (Approval a : approvals) {
                JSONObject o = new JSONObject();
                o.put("id", a.id); o.put("title", a.title); o.put("detail", a.detail);
                o.put("accountId", a.accountId); o.put("status", a.status); o.put("ts", a.ts);
                apprArr.put(o);
            }
            JSONArray stockArr = new JSONArray();
            for (Stock s : stock) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("title", s.title); o.put("status", s.status);
                o.put("accountId", s.accountId); o.put("ts", s.ts);
                stockArr.put(o);
            }
            JSONArray skillArr = new JSONArray();
            for (Skill s : skills) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("title", s.title);
                o.put("body", s.body); o.put("category", s.category);
                skillArr.put(o);
            }
            prefs.edit()
                    .putString("rooms", roomsArr.toString())
                    .putString("messages", msgArr.toString())
                    .putString("polls", pollArr.toString())
                    .putString("approvals", apprArr.toString())
                    .putString("stock", stockArr.toString())
                    .putString("skills", skillArr.toString())
                    .apply();
        } catch (Exception ignored) { }
    }
}
