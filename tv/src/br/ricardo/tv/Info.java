package br.ricardo.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Clima (Open-Meteo) e catálogo (TMDB). O que falhar vira um aviso curto na tela, em vez de sumir calado. */
final class Info {
    private static final Locale BR = new Locale("pt", "BR");
    static final class Title { String type, kind, name, meta, overview, image; int id; }

    String temp, sky, forecast, weatherProblem, listProblem;
    final List<Title> titles = new ArrayList<>();

    static byte[] bytes(String url, String token) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
        try {
            if (c.getResponseCode() == 401) throw new IOException("chave recusada");
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    /** Aceita a chave curta ou o token longo do TMDB. */
    static JSONObject tmdb(String path, String key) throws Exception {
        boolean token = key.length() > 60;
        String url = "https://api.themoviedb.org/3/" + path + (path.contains("?") ? "&" : "?") + "language=pt-BR"
                + (token ? "" : "&api_key=" + URLEncoder.encode(key, "UTF-8"));
        return new JSONObject(new String(bytes(url, token ? key : null), "UTF-8"));
    }

    private static List<Title> list(String path, String type, String kind, String key, int max) throws Exception {
        List<Title> out = new ArrayList<>();
        JSONArray all = tmdb(path, key).getJSONArray("results");
        for (int n = 0; n < all.length() && out.size() < max; n++) {
            JSONObject m = all.getJSONObject(n);
            if (m.isNull("backdrop_path")) continue;
            Title t = new Title();
            t.type = type; t.kind = kind; t.id = m.getInt("id");
            t.name = m.optString("title", m.optString("name", ""));
            t.image = "https://image.tmdb.org/t/p/w1280" + m.getString("backdrop_path");
            t.overview = m.optString("overview", "");
            String date = m.optString("release_date", m.optString("first_air_date", ""));
            double v = m.optDouble("vote_average", 0);
            t.meta = kind + (v > 0 ? "   ★ " + String.format(BR, "%.1f", v) : "") + (date.length() >= 4 ? "   " + date.substring(0, 4) : "");
            if (!t.name.isEmpty()) out.add(t);
        }
        return out;
    }

    static Info load(String key, String city, boolean kids) {
        Info i = new Info();
        if (key.isEmpty()) i.listProblem = "Falta a chave TMDB: abra Ajustes, Configurar pelo celular";
        else try {
            List<List<Title>> all = new ArrayList<>();
            if (kids) {
                all.add(list("discover/tv?with_genres=10762&sort_by=popularity.desc", "tv", "Série infantil", key, 10));
                all.add(list("discover/movie?with_genres=16,10751&certification_country=BR&certification.lte=L&sort_by=popularity.desc", "movie", "Filme infantil", key, 10));
            } else {
                all.add(list("trending/movie/week", "movie", "Filme", key, 8));
                all.add(list("trending/tv/week", "tv", "Série", key, 8));
                all.add(list("discover/movie?with_genres=99&sort_by=popularity.desc&vote_count.gte=40", "movie", "Documentário", key, 6));
            }
            for (int n = 0; n < 10; n++) for (List<Title> l : all) if (n < l.size()) i.titles.add(l.get(n));
        } catch (Exception e) {
            i.listProblem = "TMDB: " + why(e);
        }
        try {
            if (city.isEmpty()) throw new IOException("escolha a cidade em Ajustes");
            weather(i, city);
        } catch (Exception e) {
            i.weatherProblem = "Clima: " + why(e);
        }
        return i;
    }

    private static String why(Exception e) {
        if (e instanceof java.net.UnknownHostException) return "sem internet";
        if (e instanceof javax.net.ssl.SSLException) return "confira a data e a hora da TV";
        if (e instanceof java.net.SocketTimeoutException) return "a internet demorou";
        String m = e.getMessage();
        return m == null ? e.getClass().getSimpleName() : m.length() > 60 ? m.substring(0, 60) : m;
    }

    /** "Santos/SP", "Santos - SP" e "Santos, SP" viram "Santos": a busca não aceita o estado junto. */
    static String cityName(String s) { return s.split("[/,(]| - ")[0].trim(); }

    private static void weather(Info i, String city) throws Exception {
        JSONArray found = new JSONObject(new String(bytes("https://geocoding-api.open-meteo.com/v1/search?count=10&language=pt&name="
                + URLEncoder.encode(cityName(city), "UTF-8"), null), "UTF-8")).optJSONArray("results");
        if (found == null) throw new IOException("não achei a cidade " + city);
        JSONObject g = found.getJSONObject(0);
        for (int n = found.length() - 1; n >= 0; n--)
            if ("BR".equals(found.getJSONObject(n).optString("country_code"))) g = found.getJSONObject(n);
        JSONObject all = new JSONObject(new String(bytes("https://api.open-meteo.com/v1/forecast?current=temperature_2m,weather_code"
                + "&daily=temperature_2m_max,temperature_2m_min&forecast_days=4&timezone=auto&latitude="
                + g.getDouble("latitude") + "&longitude=" + g.getDouble("longitude"), null), "UTF-8"));
        JSONObject c = all.getJSONObject("current"), d = all.getJSONObject("daily");
        int code = c.getInt("weather_code");
        i.sky = g.optString("name", city) + ", " + (code == 0 ? "céu limpo" : code <= 2 ? "parcialmente nublado" : code == 3 ? "nublado"
                : code <= 48 ? "neblina" : code <= 82 ? "chuva" : code <= 86 ? "neve" : "tempestade");
        i.temp = Math.round(c.getDouble("temperature_2m")) + "°";
        StringBuilder out = new StringBuilder();
        for (int n = 1; n <= 3; n++) {
            String day = new SimpleDateFormat("EEE", BR).format(new SimpleDateFormat("yyyy-MM-dd", BR).parse(d.getJSONArray("time").getString(n)));
            out.append(n > 1 ? "     " : "").append(day.replace(".", "")).append(' ')
                    .append(Math.round(d.getJSONArray("temperature_2m_max").getDouble(n))).append("°/")
                    .append(Math.round(d.getJSONArray("temperature_2m_min").getDouble(n))).append('°');
        }
        i.forecast = out.toString();
    }
}
