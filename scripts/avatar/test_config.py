"""Exercise the adapter locally without reference media, SSH or a GPU."""
import os
import subprocess
import tempfile
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from threading import Thread

SCRIPT = Path(__file__).with_name("indextts.sh")


class VoiceStub(BaseHTTPRequestHandler):
    def do_POST(self):
        self.server.payload = self.rfile.read(int(self.headers["Content-Length"]))
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b"test-response")

    def log_message(self, *args):
        pass


class AdapterTest(unittest.TestCase):
    def test_no_configuration(self):
        response = subprocess.run([str(SCRIPT)], env={"PATH": os.environ["PATH"]},
                                  input=b"sample", capture_output=True)
        self.assertNotEqual(response.returncode, 0)
        self.assertFalse(response.stdout)

    def test_reference_uses_generic_filename(self):
        with tempfile.TemporaryDirectory() as temp, HTTPServer(("127.0.0.1", 0), VoiceStub) as server:
            ref = Path(temp, "private file, sample;1.wav")
            ref.write_bytes(b"synthetic-reference")
            worker = Thread(target=server.serve_forever, daemon=True)
            worker.start()
            self.addCleanup(worker.join)
            try:
                result = subprocess.run([str(SCRIPT)], env={
                    "PATH": os.environ["PATH"],
                    "AVATAR_REFERENCE_AUDIO": str(ref),
                    "AVATAR_TTS_URL": f"http://127.0.0.1:{server.server_port}/tts",
                }, input="测试回答".encode(), capture_output=True, check=True, timeout=5)
            finally:
                server.shutdown()
            self.assertEqual(result.stdout, b"test-response")
            self.assertIn(b'filename="reference.wav"', server.payload)
            self.assertIn(b"synthetic-reference", server.payload)
            self.assertIn("测试回答".encode(), server.payload)
            self.assertNotIn(ref.name.encode(), server.payload)
            self.assertNotIn(temp.encode(), server.payload)


if __name__ == "__main__":
    unittest.main()
