package com.resizevalue.hm30;

public final class StreamsCheck {
    public static void main(String[] args) {
        String[] defaults = Streams.candidates("", "");
        assert defaults.length == 8 && defaults[0].equals(Streams.DEFAULT);
        for (String url : defaults) assert Streams.valid(url);
        assert Streams.candidates("", defaults[5])[0].equals(defaults[5]);
        assert Streams.candidates("", "rtsp://10.0.2.2:18554/test")[0].equals(Streams.DEFAULT);
        assert Streams.candidates("rtsp://10.0.2.2:18554/hevc", defaults[4]).length == 1;
        assert Streams.valid("rtsp://10.0.2.2:18554/hevc");
        assert Streams.valid("rtsp://192.168.144.25:8554/video1?stream=1");
        for (String bad : new String[]{"file://192.168.0.1:8554/stream", "rtsp://256.1.2.3:554/path",
            "rtsp://host:8554/main.264", "rtsp://1.2.3.4:0/test", "rtsp://1.2.3.4:65536/test",
            "rtsp://user@1.2.3.4:8554/test", "rtsp://1.2.3.4:554/", "rtsp://01.2.3.4:554/a",
            "rtsp://1.2.3.4:554/a b", "rtsp://1.2.3.4:554/%"}) assert !Streams.valid(bad) : bad;
        System.out.println("Stream validation and selection passed");
    }
}
