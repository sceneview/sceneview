// Read JPEG frame dimensions without decompressing pixels. Walk every scan so a
// second frame or a later height override cannot change the dimensions we checked.
export function checkJpeg(data: string): void {
  const jpeg = atob(data);
  const byte = (offset: number) => jpeg.charCodeAt(offset);
  const word = (offset: number) => byte(offset) * 256 + byte(offset + 1);
  const invalid = () => new Error("Invalid or unsupported JPEG");
  if (word(0) !== 0xffd8) throw invalid();

  let offset = 2;
  let frame = false;
  let scanned = false;
  let inScan = false;
  while (offset < jpeg.length) {
    if (inScan) offset = jpeg.indexOf("\xff", offset);
    if (offset < 0 || byte(offset++) !== 0xff) throw invalid();
    while (byte(offset) === 0xff) offset++;
    const marker = byte(offset++);
    if (inScan && (marker === 0 || (marker >= 0xd0 && marker <= 0xd7))) continue;
    inScan = false;
    if (marker === 0xd9 && scanned && offset === jpeg.length) return;

    const length = word(offset);
    if (!(length >= 2 && offset + length <= jpeg.length)) throw invalid();
    if (marker === 0xc0 || marker === 0xc1 || marker === 0xc2) {
      const height = word(offset + 3);
      const width = word(offset + 5);
      const components = byte(offset + 7);
      if (frame || components < 1 || components > 4 || length !== 8 + components * 3) throw invalid();
      if (!width || !height || width > 768 || height > 768) throw new Error("JPEG dimensions must be 1-768 px");
      frame = true;
    } else if (marker === 0xda) {
      if (!frame || length < 8 || length !== 6 + 2 * byte(offset + 2)) throw invalid();
      scanned = inScan = true;
    } else if (!(marker === 0xc4 || marker === 0xdb || marker === 0xdd || marker === 0xfe ||
        (marker >= 0xe0 && marker <= 0xef))) {
      throw invalid();
    }
    offset += length;
  }
  throw invalid();
}
