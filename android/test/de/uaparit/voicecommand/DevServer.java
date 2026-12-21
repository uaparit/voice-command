/*
 * The service on the PC for the Pebble emulator:
 * java ... DevServer <port> <key>
 */

package de.uaparit.voicecommand;

import java.util.List;
import java.util.Map;

public final class DevServer {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(args[0]);
        String key = args[1];
        Map<String, String> contacts = CommandHandler.parseContacts("Mama = +49 170 1234567\nMom = +49 170 1234567\nLisa = 0172 1111\n");
        NoteBook notes = NoteBook.parse("");
        int[] ends = {0};
        CommandProcessor p = new CommandProcessor(new CommandProcessor.Config() {
            public Map<String, String> contacts() { return contacts; }
            public List<String> noteLists() { return notes.listNames(); }
            public boolean testMode() { return false; }
        }, new CommandProcessor.Actions() {
            public boolean call(String n) { System.out.println("CALL " + n); return true; }
            public String sms(String n, String m) { System.out.println("SMS " + n + ": " + m); return null; }
            public String signal(String n, String m) { System.out.println("SIGNAL " + n + ": " + m); return null; }
            // Every other time already over, like when the other side hung up
            public String hangup() { System.out.println("HANG UP"); return ++ends[0] % 2 == 0 ? CommandProcessor.NO_CALL : null; }
            public String ring() { System.out.println("RING"); return null; }
            public boolean stopRing() { System.out.println("STOP RINGING"); return ++ends[0] % 2 != 0; }
            public String flashlight(boolean on) { System.out.println("FLASHLIGHT " + on); return null; }
            public String remind(long at, String t) { System.out.println("REMINDER " + at + ": " + t); return null; }
            public String note(String l, String t) {
                System.out.println("NOTE " + l + ": " + t);
                return notes.addNote(notes.listNamed(l).id, t, System.currentTimeMillis()) == null ? "Fehler" : null;
            }
            public String newList(String name) {
                System.out.println("LIST " + name);
                return notes.addList(name) == null ? "Liste gibt es schon" : null;
            }
        }, System::currentTimeMillis);
        LocalHttpServer server = new LocalHttpServer((pa, body) -> {
            LocalHttpServer.Response r = p.handle(pa, body);
            System.out.println(pa + " -> " + r.status + " " + r.text.replace("\n", " | "));
            return r;
        }, new RequestAuth(() -> key, System::currentTimeMillis));
        server.start(port);
        System.out.println("DevServer on 127.0.0.1:" + port);
        Thread.sleep(Long.MAX_VALUE);
    }
}
