package tv.nvgh;

final class ImageSampling {
    // Keep enough pixels for center-crop, but cap the area even for panoramic inputs.
    static int sample(int w, int h, int targetW, int targetH) {
        if (w <= 0 || h <= 0 || targetW <= 0 || targetH <= 0) return 1;
        int sample = 1;
        long limit = Math.min(1024L * 1024, 4L * targetW * targetH);
        while ((w / 2 >= targetW && h / 2 >= targetH) || (long) w * h > limit) {
            sample *= 2;
            w = (w + 1) >>> 1;
            h = (h + 1) >>> 1;
        }
        return sample;
    }
}
