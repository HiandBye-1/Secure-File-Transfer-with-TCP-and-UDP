package tcp;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
final class CountingStreams {

    private CountingStreams() {}

    static final class In extends FilterInputStream {
        private long count;

        In(InputStream in) {
            super(in);
        }

        long count() {
            return count;
        }
        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }
        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }
    }
    static final class Out extends FilterOutputStream {
        private long count;

        Out(OutputStream out) {
            super(out);
        }

        long count() {
            return count;
        }
        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }
        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }
    }
}
