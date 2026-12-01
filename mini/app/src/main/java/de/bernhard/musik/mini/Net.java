package de.bernhard.musik.mini;

import android.os.Build;
import android.util.Base64;
import android.util.Log;

import org.conscrypt.Conscrypt;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.security.KeyStore;
import java.security.Provider;
import java.security.Security;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Netzwerk für alte Androids: Android 4.4 kann von sich aus kein aktuelles TLS und kennt
 * viele heutige Stammzertifikate nicht (z. B. Let's Encrypt). Deshalb bringt die App
 * Conscrypt (aktuelles TLS) und eine eigene Zertifikatsliste mit.
 */
public final class Net {
    private static final String TAG = "mini-net";
    public static final String UA = "bTUNES-Mini/1.0 (Android; github.com/BarneyGamble332/bTUNES)";
    private static boolean ready;

    private Net() {}

    public static synchronized void ensureInit() {
        if (ready) return;
        ready = true;
        if (Build.VERSION.SDK_INT >= 25) return; // neuere Androids können das selbst
        Provider prov = null;
        try {
            prov = Conscrypt.newProvider();
            Security.insertProviderAt(prov, 1);
        } catch (Throwable t) {
            Log.w(TAG, "Conscrypt nicht verfügbar", t);
            prov = null;
        }
        try {
            X509TrustManager tm = new BothTrust(systemTrust(), bundledTrust());
            SSLContext ctx = prov != null ? SSLContext.getInstance("TLS", prov) : SSLContext.getInstance("TLSv1.2");
            ctx.init(null, new TrustManager[]{tm}, null);
            HttpsURLConnection.setDefaultSSLSocketFactory(new ModernFactory(ctx.getSocketFactory()));
        } catch (Throwable t) {
            Log.w(TAG, "TLS-Einrichtung fehlgeschlagen", t);
        }
    }

    private static X509TrustManager systemTrust() throws Exception {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init((KeyStore) null);
        for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        return null;
    }

    private static X509TrustManager bundledTrust() {
        try (InputStream in = App.ctx().getAssets().open("cacerts.pem")) {
            String pem = new String(readAll(in), "UTF-8");
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            int n = 0, at = 0;
            while (true) {
                int b = pem.indexOf("-----BEGIN CERTIFICATE-----", at);
                if (b < 0) break;
                int e = pem.indexOf("-----END CERTIFICATE-----", b);
                if (e < 0) break;
                String body = pem.substring(b + 27, e).replaceAll("\\s", "");
                at = e + 25;
                try {
                    byte[] der = Base64.decode(body, Base64.DEFAULT);
                    ks.setCertificateEntry("ca" + (n++), cf.generateCertificate(new ByteArrayInputStream(der)));
                } catch (Exception ignored) {
                }
            }
            TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            f.init(ks);
            for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        } catch (Exception e) {
            Log.w(TAG, "Keine mitgelieferten Zertifikate", e);
        }
        return null;
    }

    /** Vertraut, wenn entweder das System oder die mitgelieferte Liste das Zertifikat kennt. */
    private static final class BothTrust implements X509TrustManager {
        private final X509TrustManager a, b;

        BothTrust(X509TrustManager a, X509TrustManager b) {
            this.a = a;
            this.b = b;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] c, String t) throws CertificateException {
            if (a != null) a.checkClientTrusted(c, t);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] c, String t) throws CertificateException {
            CertificateException first = null;
            if (b != null) {
                try {
                    b.checkServerTrusted(c, t);
                    return;
                } catch (CertificateException e) {
                    first = e;
                }
            }
            if (a != null) {
                a.checkServerTrusted(c, t);
                return;
            }
            if (first != null) throw first;
            throw new CertificateException("Keine Vertrauensquelle");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> l = new ArrayList<>();
            if (a != null) for (X509Certificate x : a.getAcceptedIssuers()) l.add(x);
            if (b != null) for (X509Certificate x : b.getAcceptedIssuers()) l.add(x);
            return l.toArray(new X509Certificate[0]);
        }
    }

    /** Schaltet TLS 1.2/1.3 ein und setzt den Servernamen (SNI). */
    private static final class ModernFactory extends SSLSocketFactory {
        private final SSLSocketFactory d;

        ModernFactory(SSLSocketFactory d) {
            this.d = d;
        }

        private Socket fix(Socket s, String host) {
            if (s instanceof SSLSocket) {
                SSLSocket ss = (SSLSocket) s;
                List<String> want = new ArrayList<>();
                for (String p : ss.getSupportedProtocols())
                    if (p.equals("TLSv1.3") || p.equals("TLSv1.2") || p.equals("TLSv1.1") || p.equals("TLSv1")) want.add(p);
                if (!want.isEmpty()) ss.setEnabledProtocols(want.toArray(new String[0]));
                if (host != null) {
                    try {
                        if (Conscrypt.isConscrypt(ss)) Conscrypt.setHostname(ss, host);
                    } catch (Throwable ignored) {
                    }
                }
            }
            return s;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return d.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return d.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return fix(d.createSocket(s, host, port, autoClose), host);
        }

        @Override
        public Socket createSocket() throws IOException {
            return fix(d.createSocket(), null);
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return fix(d.createSocket(host, port), host);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress la, int lp) throws IOException {
            return fix(d.createSocket(host, port, la, lp), host);
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return fix(d.createSocket(host, port), null);
        }

        @Override
        public Socket createSocket(InetAddress a, int port, InetAddress la, int lp) throws IOException {
            return fix(d.createSocket(a, port, la, lp), null);
        }
    }

    // ---------- einfache Abrufe ----------

    public static HttpURLConnection open(String url) throws IOException {
        ensureInit();
        HttpURLConnection c = null;
        for (int hop = 0; hop < 6; hop++) {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", UA);
            c.setInstanceFollowRedirects(false);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("Weiterleitung ohne Ziel");
                url = new URL(new URL(url), loc).toString(); // auch http↔https
                continue;
            }
            if (code >= 400) {
                c.disconnect();
                throw new IOException("HTTP " + code);
            }
            return c;
        }
        throw new IOException("Zu viele Weiterleitungen");
    }

    public static byte[] bytes(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream in = c.getInputStream()) {
            return readAll(in);
        } finally {
            c.disconnect();
        }
    }

    public static String text(String url) throws IOException {
        return new String(bytes(url), "UTF-8");
    }

    public interface Progress {
        /** @return false = abbrechen */
        boolean on(long done, long total);
    }

    public static void download(String url, File to, Progress p) throws IOException {
        File tmp = new File(to.getPath() + ".part");
        HttpURLConnection c = open(url);
        long total = c.getContentLength();
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[32768];
            long done = 0, last = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (done - last > 200000) {
                    last = done;
                    if (p != null && !p.on(done, total)) throw new IOException("abgebrochen");
                }
            }
        } catch (IOException e) {
            tmp.delete();
            throw e;
        } finally {
            c.disconnect();
        }
        if (!tmp.renameTo(to)) throw new IOException("Speichern fehlgeschlagen");
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    public static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
