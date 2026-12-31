package com.booker.g13;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

/** Explicit, user-initiated Wikimedia Commons file search. Only fetch raster thumbnails. */
final class CommonsIcons {
    interface Download {
        byte[] get(URI uri, int limit) throws IOException;
    }

    static byte[] download(URI uri, int limit) throws IOException {
        var connection = (java.net.HttpURLConnection) uri.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("User-Agent", "G13ProfileEditor/2.0 (https://github.com/scott-wi/linux-g13-driver)");
        try {
            if (connection.getResponseCode() != 200)
                throw new IOException("Wikimedia returned HTTP " + connection.getResponseCode());
            try (var stream = connection.getInputStream()) {
                byte[] bytes = stream.readNBytes(limit + 1);
                if (bytes.length > limit) throw new IOException("Wikimedia response too large.");
                return bytes;
            }
        } finally { connection.disconnect(); }
    }

    static void search(String query, Download download, Consumer<IconSearch.Match> found) throws IOException {
        URI search = URI.create("https://commons.wikimedia.org/w/api.php?action=query&format=xml"
                + "&generator=search&gsrnamespace=6&gsrlimit=8&prop=imageinfo&iiprop=url&iiurlwidth=128"
                + "&gsrsearch=" + URLEncoder.encode(query.strip(), StandardCharsets.UTF_8));
        byte[] response = download.get(search, 512 * 1024);
        org.w3c.dom.Document document;
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(response));
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException error) {
            throw new IOException("Cannot read Wikimedia search results.", error);
        }
        if (document.getElementsByTagName("error").getLength() > 0)
            throw new IOException("Wikimedia could not complete the search. Try a different query.");
        var pages = document.getElementsByTagName("page");
        int loaded = 0;
        for (int i = 0; i < Math.min(8, pages.getLength()); i++) {
            if (Thread.currentThread().isInterrupted()) return;
            Element page = (Element) pages.item(i);
            Element info = (Element) page.getElementsByTagName("ii").item(0);
            if (info == null) continue;
            try {
                URI image = URI.create(info.getAttribute("thumburl"));
                if (!"https".equals(image.getScheme()) || !"upload.wikimedia.org".equals(image.getHost())
                        || image.getPort() != -1 || image.getUserInfo() != null) continue;
                var icon = ProfileStore.readIcon(download.get(image, ProfileStore.MAX_ICON_BYTES));
                found.accept(new IconSearch.Match(page.getAttribute("title").replaceFirst("^File:", ""), "Wikimedia Commons", icon));
                loaded++;
            } catch (IOException | IllegalArgumentException ignored) {
                // A missing thumbnail or unsupported format should not discard other results.
            }
        }
        if (loaded == 0 && pages.getLength() > 0) throw new IOException("Could not load any matching thumbnails.");
    }
}
