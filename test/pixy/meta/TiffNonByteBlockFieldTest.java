package pixy.meta;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import pixy.meta.iptc.IPTC;
import pixy.meta.iptc.IPTCApplicationTag;
import pixy.meta.iptc.IPTCDataSet;
import pixy.meta.xmp.XMP;

/**
 * TIFF writers do not always store the embedded metadata blocks as BYTE / UNDEFINED: Photoshop
 * and others write IPTC-NAA (tag 33723) as LONG, some tools write XMP (tag 700) as ASCII.
 * Reading already handled LONG IPTC; removing and inserting cast the field value to byte[] and
 * failed with a ClassCastException.
 */
class TiffNonByteBlockFieldTest {

	private static final String XMP_PACKET = "<x:xmpmeta xmlns:x='adobe:ns:meta/'>"
			+ "<rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#'>"
			+ "<rdf:Description rdf:about='' xmlns:dc='http://purl.org/dc/elements/1.1/'>"
			+ "<dc:format>image/tiff</dc:format></rdf:Description></rdf:RDF></x:xmpmeta>";

	/** One IPTC data set (2:25 Keywords = "old"), padded with zeros to a whole number of LONGs. */
	private static final byte[] IPTC_BLOCK = {
		0x1C, 0x02, 0x19, 0x00, 0x03, 'o', 'l', 'd', 0x00, 0x00, 0x00, 0x00
	};

	@ParameterizedTest(name = "big endian: {0}")
	@ValueSource(booleans = { true, false })
	@DisplayName("TIFF: reading IPTC stored as LONG and XMP stored as ASCII")
	void read(boolean bigEndian) throws Exception {
		Map<MetadataType, Metadata> meta = Metadata.readMetadata(new ByteArrayInputStream(tiff(bigEndian)));

		IPTC iptc = (IPTC) meta.get(MetadataType.IPTC);
		assertNotNull(iptc);
		assertTrue(iptc.getDataSet(IPTCApplicationTag.KEY_WORDS).get(0).getDataAsString().equals("old"));
		assertNotNull(meta.get(MetadataType.XMP));
	}

	@ParameterizedTest(name = "big endian: {0}")
	@ValueSource(booleans = { true, false })
	@DisplayName("TIFF: removeMetadata(IPTC, XMP) with IPTC as LONG and XMP as ASCII")
	void remove(boolean bigEndian) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Map<MetadataType, Metadata> removed = assertDoesNotThrow(() -> Metadata.removeMetadata(
				new ByteArrayInputStream(tiff(bigEndian)), out, MetadataType.IPTC, MetadataType.XMP));

		// The removed blocks come back with their original bytes
		IPTC iptc = (IPTC) removed.get(MetadataType.IPTC);
		assertNotNull(iptc);
		assertArrayEquals(IPTC_BLOCK, iptc.getData());
		XMP xmp = (XMP) removed.get(MetadataType.XMP);
		assertNotNull(xmp);
		assertTrue(new String(xmp.getData(), StandardCharsets.UTF_8).startsWith(XMP_PACKET));

		Map<MetadataType, Metadata> after = Metadata.readMetadata(new ByteArrayInputStream(out.toByteArray()));
		assertFalse(after.containsKey(MetadataType.IPTC));
		assertFalse(after.containsKey(MetadataType.XMP));
	}

	@ParameterizedTest(name = "big endian: {0}")
	@ValueSource(booleans = { true, false })
	@DisplayName("TIFF: insertIPTC with update over a file whose IPTC is stored as LONG")
	void insertIptcUpdate(boolean bigEndian) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		assertDoesNotThrow(() -> Metadata.insertIPTC(new ByteArrayInputStream(tiff(bigEndian)), out,
				List.of(new IPTCDataSet(IPTCApplicationTag.OBJECT_NAME, "new")), true));

		IPTC iptc = (IPTC) Metadata.readMetadata(new ByteArrayInputStream(out.toByteArray())).get(MetadataType.IPTC);
		assertNotNull(iptc);
		assertTrue(iptc.getDataSet(IPTCApplicationTag.OBJECT_NAME).get(0).getDataAsString().equals("new"));
		assertTrue(iptc.getDataSet(IPTCApplicationTag.KEY_WORDS).get(0).getDataAsString().equals("old"));
	}

	/**
	 * A 1x1 8-bit grey uncompressed TIFF whose IPTC-NAA tag is LONG and whose XMP tag is ASCII.
	 */
	static byte[] tiff(boolean bigEndian) {
		byte[] xmp = (XMP_PACKET + '\0').getBytes(StandardCharsets.UTF_8);
		int entries = 10;
		int ifdOffset = 8;
		int dataStart = ifdOffset + 2 + entries * 12 + 4;
		int pixelOffset = dataStart;
		int xmpOffset = pixelOffset + 2; // keep word alignment
		int iptcOffset = xmpOffset + xmp.length + (xmp.length % 2);

		ByteBuffer bb = ByteBuffer.allocate(iptcOffset + IPTC_BLOCK.length)
				.order(bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
		bb.put(bigEndian ? (byte) 'M' : (byte) 'I').put(bigEndian ? (byte) 'M' : (byte) 'I');
		bb.putShort((short) 42).putInt(ifdOffset);

		bb.putShort((short) entries);
		shortEntry(bb, 256, 1);            // ImageWidth
		shortEntry(bb, 257, 1);            // ImageLength
		shortEntry(bb, 258, 8);            // BitsPerSample
		shortEntry(bb, 259, 1);            // Compression: none
		shortEntry(bb, 262, 1);            // PhotometricInterpretation: BlackIsZero
		entry(bb, 273, 4, 1, pixelOffset); // StripOffsets
		shortEntry(bb, 278, 1);            // RowsPerStrip
		entry(bb, 279, 4, 1, 1);           // StripByteCounts
		entry(bb, 700, 2, xmp.length, xmpOffset);                // XMP as ASCII
		entry(bb, 33723, 4, IPTC_BLOCK.length / 4, iptcOffset);  // IPTC-NAA as LONG
		bb.putInt(0); // no next IFD

		bb.position(pixelOffset);
		bb.put((byte) 0x80);
		bb.position(xmpOffset);
		bb.put(xmp);
		bb.position(iptcOffset);
		// LONG values are stored in the file's byte order: the original IPTC stream is what a
		// writer gets when it dumps the block as raw bytes, which is what this does
		bb.put(IPTC_BLOCK);
		return bb.array();
	}

	private static void shortEntry(ByteBuffer bb, int tag, int value) {
		bb.putShort((short) tag).putShort((short) 3).putInt(1);
		bb.putShort((short) value).putShort((short) 0);
	}

	private static void entry(ByteBuffer bb, int tag, int type, int count, int valueOrOffset) {
		bb.putShort((short) tag).putShort((short) type).putInt(count).putInt(valueOrOffset);
	}
}
