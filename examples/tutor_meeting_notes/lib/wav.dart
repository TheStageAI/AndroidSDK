import 'dart:typed_data';

/// 16-bit PCM WAV (16 kHz mono) to Float32 in [-1, 1].
/// Nothing on Android resamples for you: convert first with
///   ffmpeg -i in.m4a -ar 16000 -ac 1 -c:a pcm_s16le out.wav
Float32List read_wav_16k_mono(Uint8List bytes) {
  final b = ByteData.sublistView(bytes);
  final channels = b.getUint16(22, Endian.little);
  final rate = b.getUint32(24, Endian.little);
  final bits = b.getUint16(34, Endian.little);
  if (channels != 1 || rate != 16000 || bits != 16) {
    throw FormatException(
      'Need 16 kHz mono 16-bit WAV, got $rate Hz, '
      '$channels channel(s), $bits bit',
    );
  }
  // walk RIFF chunks to "data"
  var pos = 12;
  while (pos + 8 <= bytes.length) {
    final id = String.fromCharCodes(bytes.sublist(pos, pos + 4));
    final size = b.getUint32(pos + 4, Endian.little);
    if (id == 'data') {
      final n = size ~/ 2;
      final out = Float32List(n);
      for (var i = 0; i < n; i++) {
        out[i] = b.getInt16(pos + 8 + i * 2, Endian.little) / 32768.0;
      }
      return out;
    }
    pos += 8 + size + (size & 1);
  }
  throw const FormatException('No data chunk');
}
