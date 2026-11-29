package pl.malcerz.ebookaudioreader;
final class CalibrationMath {
    private CalibrationMath(){}
    static boolean valid(int a,long ta,int b,long tb){
        return a>=0&&b>a&&ta>=0&&tb>ta;
    }
    static double slope(int a,long ta,int b,long tb){
        if(!valid(a,ta,b,tb))throw new IllegalArgumentException("Invalid anchors");
        return (tb-ta)/(double)(b-a);
    }
    static long estimate(int offset,int anchor,long time,double slope){
        return time+Math.round((offset-anchor)*slope);
    }
    static int inverse(long time,int anchor,long at,double slope){
        return (int)Math.max(Integer.MIN_VALUE,Math.min(Integer.MAX_VALUE,anchor+Math.round((time-at)/slope)));
    }
}
