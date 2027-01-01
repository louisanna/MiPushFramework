package top.trumeet.mipushframework.main.subpage;

import android.content.Context;

import com.xiaomi.xmpush.thrift.XmPushActionContainer;
import com.xiaomi.xmsf.push.utils.RegSecUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import top.trumeet.mipush.provider.db.EventDb;
import top.trumeet.mipush.provider.entities.Event;
import top.trumeet.mipush.provider.event.EventType;
import top.trumeet.mipush.provider.event.type.TypeFactory;

/**
 * UI-independent implementation of the legacy 记录 tab data access, exposed through
 * ICoreManager (API v3). It mirrors EventListPage + EventListPageUtils so the manager can
 * render identical event rows and detail JSON without loading any UI code into the core.
 */
public final class CoreEventQuery {

    private CoreEventQuery() {
    }

    private static String error(Throwable t) {
        try {
            JSONObject o = new JSONObject();
            o.put("ok", false);
            o.put("error", String.valueOf(t));
            return o.toString();
        } catch (Throwable ignored) {
            return "{\"ok\":false}";
        }
    }

    public static String queryEvents(Context context, long lastId, int size, String packageName, String query) {
        try {
            int limit = size <= 0 ? 30 : Math.min(size, 100);
            Long last = lastId < 0 ? null : lastId;
            List<Event> events = EventListPageUtils.getEventsById(
                    last, limit, packageName == null ? "" : packageName, query == null ? "" : query);
            EventListPageUtils utils = new EventListPageUtils(context);
            JSONArray arr = new JSONArray();
            if (events != null) {
                for (Event e : events) {
                    if (e == null) continue;
                    JSONObject o = new JSONObject();
                    try {
                        EventType type = TypeFactory.createForDisplay(e);
                        XmPushActionContainer container = RegSecUtils.getContainerWithRegSec(e);
                        CharSequence titleCs = type.getTitle(context);
                        CharSequence summaryCs = type.getSummary(context);
                        String title = titleCs == null ? "" : titleCs.toString();
                        String summary = summaryCs == null ? "" : summaryCs.toString();
                        String content = summary;
                        Set<String> opts = new HashSet<>();
                        if (container != null) {
                            try {
                                content = EventListPageUtils.getDecoratedSummary(summary, container);
                            } catch (Throwable ignored) {
                            }
                            try {
                                Set<String> st = utils.getStatus(container);
                                if (st != null) opts = st;
                            } catch (Throwable ignored) {
                            }
                        }
                        String channel = "";
                        try {
                            channel = utils.getStatusDescription(e);
                        } catch (Throwable ignored) {
                        }
                        JSONArray optsArr = new JSONArray();
                        for (String s : opts) optsArr.put(s);
                        o.put("id", e.getId() == null ? 0L : e.getId());
                        o.put("packageName", e.getPkg() == null ? "" : e.getPkg());
                        o.put("title", title);
                        o.put("summary", summary);
                        o.put("content", content);
                        o.put("configOptions", optsArr);
                        o.put("disabled", opts.contains("disable"));
                        o.put("channel", channel);
                        o.put("date", e.getDate());
                        o.put("result", e.getResult());
                        o.put("type", e.getType());
                        o.put("info", e.getInfo() == null ? "" : e.getInfo());
                    } catch (Throwable t) {
                        o.put("id", e.getId() == null ? 0L : e.getId());
                        o.put("packageName", e.getPkg() == null ? "" : e.getPkg());
                        o.put("title", "");
                        o.put("summary", e.getInfo() == null ? "" : e.getInfo());
                        o.put("content", "");
                        o.put("configOptions", new JSONArray());
                        o.put("disabled", false);
                        o.put("channel", "");
                        o.put("date", e.getDate());
                        o.put("result", e.getResult());
                        o.put("type", e.getType());
                        o.put("info", e.getInfo() == null ? "" : e.getInfo());
                        o.put("parseError", String.valueOf(t));
                    }
                    arr.put(o);
                }
            }
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("events", arr);
            out.put("pageSize", limit);
            return out.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }

    public static String getEventContent(Context context, long eventId) {
        try {
            List<Event> list = EventDb.queryById(eventId + 1, 1, null, null, null);
            Event target = null;
            if (list != null) {
                for (Event x : list) {
                    if (x != null && x.getId() != null && x.getId().longValue() == eventId) {
                        target = x;
                        break;
                    }
                }
            }
            if (target == null) {
                JSONObject o = new JSONObject();
                o.put("ok", false);
                o.put("error", "event not found");
                return o.toString();
            }
            String defaultJson = "";
            String configuredJson = "";
            try {
                CharSequence j = EventListPageUtils.getJson(target);
                defaultJson = j == null ? "" : j.toString();
            } catch (Throwable t) {
                defaultJson = String.valueOf(t);
            }
            try {
                XmPushActionContainer container = RegSecUtils.getContainerWithRegSec(target);
                configuredJson = container == null
                        ? defaultJson
                        : EventListPageUtils.getContent(target, container);
            } catch (Throwable t) {
                configuredJson = String.valueOf(t);
            }
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("defaultJson", defaultJson);
            o.put("configuredJson", configuredJson);
            return o.toString();
        } catch (Throwable t) {
            return error(t);
        }
    }
}
