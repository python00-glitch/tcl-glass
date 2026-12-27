package br.ricardo.tv;

import java.io.*;
import java.net.*;
import java.util.*;

/** Página simples para preencher a chave e a cidade pelo celular. Só existe enquanto o aviso está aberto na TV. */
final class Setup implements Closeable {
    interface Got { void values(Map<String, String> v); String report(); }

    private final ServerSocket server;
    private final String code = String.valueOf(1000 + new java.security.SecureRandom().nextInt(9000));
    private final Got got;
    private volatile int wrong;

    Setup(Got got) throws IOException {
        this.got = got;
        server = new ServerSocket(8090);
        new Thread("celular") { @Override public void run() { serve(); } }.start();
    }

    String address() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return "http://" + a.getHostAddress() + ":8090/" + code;
        } catch (Exception ignored) { }
        return null;
    }

    private void serve() {
        while (!server.isClosed())
            try {
                final Socket s = server.accept();
                // cada conexão na sua linha: o navegador abre algumas de reserva e não pode travar a página
                new Thread("celular") {
                    @Override public void run() {
                        try (Socket c = s) { c.setSoTimeout(8000); answer(c); } catch (Exception ignored) { }
                    }
                }.start();
            } catch (Exception ignored) { }
    }

    private void answer(Socket s) throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "ISO-8859-1"));
        String first = in.readLine();
        int length = 0;
        for (String l; (l = in.readLine()) != null && !l.isEmpty(); )
            if (l.toLowerCase(Locale.ROOT).startsWith("content-length:")) length = Integer.parseInt(l.substring(15).trim());
        String[] w = first == null ? new String[0] : first.split(" ");
        String path = w.length < 2 ? "" : w[1].split("\\?")[0].replaceAll("/+$", "");
        String body, status = "200 OK", type = "text/html";
        if (wrong > 30 || !(path.equals("/" + code) || path.equals("/" + code + "/ficha"))) {
            if (!path.isEmpty() && !path.equals("/favicon.ico")) wrong++;     // o número tem poucas casas: não deixa adivinhar
            status = "404 Not Found";
            body = page("<p>Falta o número do fim do endereço. Confira na TV e digite tudo.</p>");
        } else if (path.endsWith("/ficha")) {
            type = "text/plain";
            body = got.report();
        } else if (w[0].equals("POST") && length < 4000) {
            char[] b = new char[length];
            for (int n = 0, r; n < length && (r = in.read(b, n, length - n)) > 0; ) n += r;
            Map<String, String> v = new HashMap<>();
            for (String p : new String(b).split("&")) {
                int e = p.indexOf('=');
                if (e > 0) v.put(p.substring(0, e), URLDecoder.decode(p.substring(e + 1), "UTF-8").trim());
            }
            got.values(v);
            body = page("<p>Pronto. Olhe para a TV.</p>");
        } else {
            body = page("<form method=post><label>Chave de API do TMDB<input name=tmdb autocomplete=off></label>"
                    + "<label>Cidade<input name=city placeholder=Santos></label><button>Salvar na TV</button></form>"
                    + "<p>O que ficar em branco não muda.</p><p><a href=/" + code + "/ficha>Ver a ficha técnica da TV</a></p>");
        }
        byte[] out = body.getBytes("UTF-8");
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + out.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
        o.write(out);
        o.flush();
    }

    private static String page(String inside) {
        return "<!DOCTYPE html><html lang=pt-BR><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>TCL Glass</title><style>body{font:18px system-ui;max-width:420px;margin:40px auto;padding:0 20px;background:#0b0e12;color:#eef2f5}"
                + "label{display:block;margin:0 0 18px}input,button{display:block;width:100%;box-sizing:border-box;font:inherit;padding:12px;margin-top:6px;"
                + "border-radius:12px;border:1px solid #3a4550;background:#161c23;color:inherit}button{background:#eef2f5;color:#0b0e12}a{color:#9ecbff}</style>"
                + "<h1>TCL Glass</h1>" + inside;
    }

    @Override public void close() { try { server.close(); } catch (IOException ignored) { } }
}
