package com.resizevalue.hm30;

import java.net.URI;
import java.util.LinkedHashSet;

final class Streams {
    static final String DEFAULT = "rtsp://192.168.144.25:8554/main.264";

    static boolean valid(String address) {
        if (address.length() > 512 ||
            !address.matches("rtsp://[0-9.]+:[0-9]{1,5}/[a-zA-Z0-9._~/?=&%+-]+")) return false;
        try {
            URI uri = URI.create(address);
            if (uri.getHost() == null || uri.getPort() < 1 || uri.getPort() > 65535) return false;
            String[] parts = uri.getHost().split("\\.", -1);
            if (parts.length != 4) return false;
            for (String part : parts) {
                if (part.length() > 1 && part.startsWith("0") || Integer.parseInt(part) > 255)
                    return false;
            }
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static String[] candidates(String manual, String last) {
        if (!manual.isEmpty()) return new String[]{manual};
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        for (String path : new String[]{"main.264", "video1", "video2", "ch01.264"})
            for (int host : new int[]{25, 26})
                urls.add("rtsp://192.168.144." + host + ":8554/" + path);
        if (urls.remove(last)) {
            LinkedHashSet<String> ordered = new LinkedHashSet<>();
            ordered.add(last);
            ordered.addAll(urls);
            urls = ordered;
        }
        return urls.toArray(new String[0]);
    }
}
