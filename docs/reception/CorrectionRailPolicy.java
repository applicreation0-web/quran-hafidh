/** Pure geometry policy prototype. All inputs are measured in native dp.
 * Not wired to the Android reader; never use inferred device class alone. */
public final class CorrectionRailPolicy {
    enum Mode { TEMPORARY, COMPACT, EXTENDED }
    enum Side { NONE, LEFT, RIGHT }
    record Decision(Mode mode, Side side, int widthDp) {}
    // Free contiguous intervals after excluding QCF, existing gutters, badges, and controls.
    static Decision choose(double freeLeftDp, double freeRightDp, double freeHeightDp,
                           double fontScale, boolean preferLeft) {
        if (!Double.isFinite(freeLeftDp) || !Double.isFinite(freeRightDp)
                || !Double.isFinite(freeHeightDp) || !Double.isFinite(fontScale)
                || fontScale <= 0 || freeHeightDp < 96)
            return new Decision(Mode.TEMPORARY, Side.NONE, 0);
        // 48dp touch target, 8dp separation. Large fonts get the compact symbol-only rail.
        double available = Math.max(0, Math.max(freeLeftDp, freeRightDp));
        if (available < 56) return new Decision(Mode.TEMPORARY, Side.NONE, 0);
        Side side = freeLeftDp > freeRightDp || freeLeftDp == freeRightDp && preferLeft
                ? Side.LEFT : Side.RIGHT;
        if (available >= 120 && fontScale <= 1.3)
            return new Decision(Mode.EXTENDED, side, Math.min(144, (int)Math.floor(available - 8)));
        return new Decision(Mode.COMPACT, side, Math.min(64, (int)Math.floor(available - 8)));
    }
    static void expect(Decision expected, Decision actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected+" != "+actual);
    }
    public static void main(String[] args) {
        Decision temporary=new Decision(Mode.TEMPORARY,Side.NONE,0);
        expect(temporary,choose(0,0,700,1,true));
        expect(temporary,choose(42.5,42.5,900,1,true)); // do not add both sides
        expect(temporary,choose(55.99,55.99,900,1,true));
        expect(new Decision(Mode.COMPACT,Side.LEFT,48),choose(56,0,500,1,true));
        expect(new Decision(Mode.COMPACT,Side.RIGHT,64),choose(15,90,500,1,true));
        expect(new Decision(Mode.EXTENDED,Side.LEFT,112),choose(120,60,500,1,true));
        expect(new Decision(Mode.EXTENDED,Side.RIGHT,144),choose(90,200,500,1,true));
        expect(new Decision(Mode.COMPACT,Side.RIGHT,64),choose(90,200,500,1.5,true));
        expect(new Decision(Mode.COMPACT,Side.RIGHT,64),choose(90,90,500,1,false));
        expect(temporary,choose(200,200,95,1,true));
        expect(temporary,choose(Double.NaN,100,500,1,true));
        expect(temporary,choose(100,100,500,Double.NaN,true));
        expect(temporary,choose(-10,-5,500,1,true));
        System.out.println("PASS 13/13 geometry decisions; no QCF resize requested");
    }
}
