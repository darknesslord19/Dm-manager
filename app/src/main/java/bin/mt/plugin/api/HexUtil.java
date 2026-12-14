package bin.mt.plugin.api;

import java.math.BigInteger;

/** Bazı eklentilerin (ör. sayı/onaltılık dönüştürücüler) kullandığı yardımcı sınıf. */
public class HexUtil {

    public static String doubleToHexString(double value) {
        long accum = Double.doubleToRawLongBits(value);
        byte[] byteRet = new byte[8];
        byteRet[7] = (byte) (accum & 0xFF);
        byteRet[6] = (byte) ((accum >> 8) & 0xFF);
        byteRet[5] = (byte) ((accum >> 16) & 0xFF);
        byteRet[4] = (byte) ((accum >> 24) & 0xFF);
        byteRet[3] = (byte) ((accum >> 32) & 0xFF);
        byteRet[2] = (byte) ((accum >> 40) & 0xFF);
        byteRet[1] = (byte) ((accum >> 48) & 0xFF);
        byteRet[0] = (byte) ((accum >> 56) & 0xFF);
        return bytesToHexString(byteRet);
    }

    public static String bytesToHexString(byte[] src) {
        if (src == null || src.length <= 0) return null;
        StringBuilder ret = new StringBuilder();
        for (byte b : src) {
            String hex = Integer.toHexString(b & 0xFF);
            if (hex.length() < 2) hex = "0" + hex;
            ret.append(hex);
        }
        return ret.toString();
    }

    public static double Hex2Bytes(String hexString) {
        byte[] arrB = hexString.getBytes();
        int iLen = arrB.length;
        byte[] arrOut = new byte[iLen / 2];
        for (int i = 0; i < iLen; i += 2) {
            String strTmp = new String(arrB, i, 2);
            arrOut[i / 2] = (byte) Integer.parseInt(strTmp, 16);
        }
        return byteArrayToDouble(arrOut);
    }

    public static double byteArrayToDouble(byte[] bytes) {
        long ff = 0xFF;
        long bitLayoutLongValue = 0;
        for (int i = 0; i < bytes.length; i++) {
            bitLayoutLongValue |= (bytes[i] & ff) << (bytes.length - i - 1) * 8;
        }
        return Double.longBitsToDouble(bitLayoutLongValue);
    }

    /** Uyumlu (otomatik) biçim. */
    public static String Hex2Bytes2(String hexString) {
        if (hexString.contains("-")) {
            hexString = hexString.replaceAll("-", "");
            return "-" + toByteArray(hexString);
        }
        if (hexString.length() <= 7 || hexString.length() > 8) {
            return "" + toByteArray(hexString);
        }
        String acv = toByteArray(hexString);
        BigInteger bigNum = new BigInteger(hexString.substring(0, 1), 16);
        int cc = Integer.parseInt(binary(bigNum.toByteArray(), 10));
        if (cc > 8) return byteArray2Int(hexString) + " (32bit)";
        return "" + acv;
    }

    /** Her zaman gösteren biçim. */
    public static String Hex2Bytes3(String hexString) {
        if (hexString.contains("-")) {
            hexString = hexString.replaceAll("-", "");
            String n = byteArray2Int(hexString);
            if (n.contains("-")) n = n.replace("-", "");
            else n = "-" + n;
            return "-" + toByteArray(hexString) + ", " + n + " (32bit)";
        }
        return toByteArray(hexString) + ", " + byteArray2Int(hexString) + " (32bit)";
    }

    public static String byteArray2Int(String hexString) {
        BigInteger bigNum = new BigInteger(hexString, 16);
        byte[] num1 = bigNum.toByteArray();
        String a = binary(num1, 2);
        String am = a.substring(1);
        String fan = am.replace("0", "*").replace("1", "0").replace("*", "1");
        BigInteger bigNum2 = new BigInteger(fan, 2);
        BigInteger c = bigNum2.add(BigInteger.ONE);
        String sign = a.startsWith("0") ? "+" : "-";
        return sign + c;
    }

    /** byte[]'i istenen tabanda (radix) metne çevirir. */
    public static String binary(byte[] bytes, int radix) {
        return new BigInteger(1, bytes).toString(radix);
    }

    /** Onaltılık metni ondalık (10 tabanlı) metne çevirir. */
    public static String toByteArray(String hexString) {
        BigInteger bigNum = new BigInteger(hexString, 16);
        return binary(bigNum.toByteArray(), 10);
    }

    /** Ondalık metni onaltılık metne çevirir. */
    public static String toHex(String decimalString) {
        BigInteger bigNum = new BigInteger(decimalString);
        return binary(bigNum.toByteArray(), 16);
    }
}
