package com.winlator.xserver.events;

import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.xserver.Window;

import java.io.IOException;

/** Core X11 FocusIn (9) / FocusOut (10) event. */
public class FocusChangeEvent extends Event {
    private final Window event;
    private final int detail;
    private final int mode;

    public FocusChangeEvent(boolean in, Window event, int detail, int mode) {
        super(in ? 9 : 10);
        this.event = event;
        this.detail = detail;
        this.mode = mode;
    }

    @Override
    public void send(short sequenceNumber, XOutputStream outputStream) throws IOException {
        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(code);
            outputStream.writeByte((byte)detail);
            outputStream.writeShort(sequenceNumber);
            outputStream.writeInt(event.id);
            outputStream.writeByte((byte)mode);
            outputStream.writePad(23);
        }
    }
}
