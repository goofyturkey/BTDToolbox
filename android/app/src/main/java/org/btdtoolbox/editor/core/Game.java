package org.btdtoolbox.editor.core;

/** Game profiles from Games.cs, GeneralMethods.ReturnJetName and ZipForm.StartUp. */
public enum Game {
    BTD5("BTD5.jet"), BTDB("data.jet"), BMC("data.jet");

    public final String jetName;

    Game(String jetName) {
        this.jetName = jetName;
    }

    public char[] password(String supplied) {
        if (supplied.isEmpty() && this != BTDB) return "Q%_{6#Px]]".toCharArray();
        return supplied.toCharArray();
    }
}
