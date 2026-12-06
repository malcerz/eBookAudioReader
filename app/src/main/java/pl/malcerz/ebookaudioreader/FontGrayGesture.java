package pl.malcerz.ebookaudioreader;

/** One reader-height of vertical travel spans the full grayscale range. */
final class FontGrayGesture {
    static float adjust(float current,float upwardPixels,float readerHeight){
        return Math.max(0f,Math.min(255f,current+255f*upwardPixels/Math.max(1f,readerHeight)));
    }
}
