package com.resizevalue.hm30;

import com.resizevalue.hm30.SiyiCamera.Profile;

public final class CameraCheck {
    public static void main(String[] args) throws Exception {
        SiyiCamera camera = new SiyiCamera("127.0.0.1");
        assert camera.model().equals("A8 mini");
        assert camera.firmware().equals("v0.3.3");
        assert camera.read(1).id == 1 && camera.read(0).id == 0;
        assert camera.recordState() == 0;
        assert camera.photo();
        assert camera.toggle(1) == 0;
        Profile video = new Profile(1, 2, 1920, 1080, 4200, 0);
        Profile record = new Profile(0, 2, 3840, 2160, 20000, 0);
        assert camera.write(video) && camera.read(1).matches(video);
        assert camera.write(record) && camera.read(0).matches(record);
        assert camera.toggle(0) == 1 && camera.toggle(1) == 0;
        assert camera.toggle(0) == -1 && camera.recordState() == 0;
        for (Profile invalid : new Profile[]{new Profile(1,1,3840,2160,4000,0),
                new Profile(1,1,1280,720,65536,0), new Profile(1,0,1280,720,3000,0),
                new Profile(0,1,1280,720,99,0)}) {
            try {
                invalid.payload();
                throw new AssertionError("Invalid profile accepted");
            } catch (IllegalArgumentException expected) {}
        }
        System.out.println("Camera profiles, SD controls, validation and unconfirmed toggle passed");
    }
}
