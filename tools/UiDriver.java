import java.awt.*; import java.awt.event.KeyEvent; import java.awt.image.BufferedImage; import javax.imageio.ImageIO; import java.io.File;
/** Drives a real window with java.awt.Robot (see CLAUDE.md "Checking the real app"). 
 * java tools/UiDriver.java shot out.png [x y w h] | click x y | keys ctrl+z esc ... | type text */
public class UiDriver { public static void main(String[] a) throws Exception {
  Robot r = new Robot(); r.setAutoDelay(40);
  switch (a[0]) {
    case "shot" -> { Rectangle b = a.length > 2 ? new Rectangle(Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]),Integer.parseInt(a[5])) : new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
      ImageIO.write(r.createScreenCapture(b), "png", new File(a[1])); System.out.println("screen " + Toolkit.getDefaultToolkit().getScreenSize()); }
    case "click" -> { r.mouseMove(Integer.parseInt(a[1]), Integer.parseInt(a[2])); r.mousePress(16); r.mouseRelease(16); }
    case "keys" -> { for (int i = 1; i < a.length; i++) { String[] parts = a[i].split("\\+"); int[] codes = new int[parts.length];
        for (int j = 0; j < parts.length; j++) codes[j] = code(parts[j]);
        for (int c : codes) r.keyPress(c); for (int j = codes.length - 1; j >= 0; j--) r.keyRelease(codes[j]); } }
    case "type" -> { for (char c : a[1].toCharArray()) { boolean up = Character.isUpperCase(c); int k = KeyEvent.getExtendedKeyCodeForChar(Character.toLowerCase(c));
        if (c == ',') k = KeyEvent.VK_COMMA; if (up) r.keyPress(KeyEvent.VK_SHIFT); r.keyPress(k); r.keyRelease(k); if (up) r.keyRelease(KeyEvent.VK_SHIFT); } }
  }
  r.delay(300);
}
static int code(String s) { return switch (s.toLowerCase()) { case "ctrl" -> KeyEvent.VK_CONTROL; case "shift" -> KeyEvent.VK_SHIFT; case "alt" -> KeyEvent.VK_ALT;
  case "esc" -> KeyEvent.VK_ESCAPE; case "enter" -> KeyEvent.VK_ENTER; case "tab" -> KeyEvent.VK_TAB; case "down" -> KeyEvent.VK_DOWN; case "up" -> KeyEvent.VK_UP; case "right" -> KeyEvent.VK_RIGHT; case "left" -> KeyEvent.VK_LEFT; case "bs" -> KeyEvent.VK_BACK_SPACE; case "f1" -> KeyEvent.VK_F1;
  default -> KeyEvent.getExtendedKeyCodeForChar(s.charAt(0)); }; }
}
