# pixymeta
Java image metadata CRUD tool - a pure Java image metadata manipulation tool.
This is the meta data related part branched out from icafe repository.

> **About this fork.** PIXYMETA is the work of Wen Yu ([dragon66](https://github.com/dragon66)).
> The original repository is [dragon66/pixymeta](https://github.com/dragon66/pixymeta). This fork,
> maintained by [akitogo](https://www.akitogo.com), keeps the library building on current Java,
> fixes bugs found in production, and publishes releases to Maven Central. All credit for the
> design and the bulk of the code goes to the original author. See [Credits](#credits).
>
> Background and usage examples:
> [Reading and writing image metadata with Java or ColdFusion](https://www.akitogo.com/blog/reading-and-writing-image-metadata-with-java-or-coldfusion)

Requirements
----------------------------------------
- Java 11 or later (the release builds and tests run on Java 21)
- SLF4J API 2.0.17

PIXYMETA logs through the SLF4J API only and ships no logging backend. Add the SLF4J binding of
your choice (Logback, Log4j 2, slf4j-simple, ...) to your own classpath; without one, SLF4J falls
back to its no-op logger.

Image metadata manipulation:
----------------------------------------
- JPEG and TIFF EXIF data manipulation
   * Insert EXIF data into JPEG.
   * Extract EXIF data from JPEG.
   * Remove EXIF data and other insignificant APPn segments from JPEG.
   * Insert EXIF data into TIFF.
   * Read EXIF data embedded in TIFF.
- JPEG and TIFF ICC Profile support
   * Insert ICC profile to JPEG and TIFF.
   * Extract ICC profile from JPEG and TIFF.
- JPEG and TIFF IPTC metadata support
   * Insert IPTC directly to TIFF via RichTiffIPTC tag.
   * Insert IPTC to JPEG via APP13 Photoshop IRB
   * Extract IPTC from both TIFF and JPEG
- JPEG and TIFF Photoshop IRB metadata support
   * Insert IRB into JPEG via APP13 segment
   * Insert IRB into TIFF via tag PHOTOSHOP.
   * Extract IRB data from both JPEG and TIFF.
- JPEG, GIF, PNG, TIFF, WebP XMP metadata support
   * Insert XMP metada into JPEG, GIF, PNG, TIFF and WebP image
   * Extract XMP metadata from JPEG, GIF, PNG, TIFF and WebP image
   * In case of JPEG, handle normal XMP and extendedXMP which cannot fit into one APP1 segment
- PNG and GIF metadata removal
   * `Metadata.removeMetadata` removes EXIF (`eXIf`), XMP, ICC profiles (`iCCP`), IPTC/Photoshop
     raw profiles, comments, all text chunks (`PNG_TEXTUAL`) and `tIME` from PNG, and comments,
     XMP and ICC profiles from GIF; image data (every GIF frame) is copied unchanged
- WebP metadata support
   * Read, insert and remove EXIF, XMP and ICC profiles in lossy, lossless, alpha and animated WebP
   * A simple WebP file is converted to the extended format (a `VP8X` header is added) when
     metadata is inserted; the image data is copied unchanged
   * Metadata only: PIXYMETA does not encode or decode WebP images (converting e.g. a JPEG to
     WebP needs a separate encoder such as `cwebp`)
   * WebP has no place for IPTC, Photoshop IRB or comments, so `insertIPTC`, `insertIRB`,
     `insertIRBThumbnail` and `insertComments` are not supported; store such fields as XMP instead.
     As for every format, an unsupported call logs a message and copies the image to the output
     stream unchanged
   * An EXIF thumbnail cannot be generated from a WebP image; `insertExif` writes a thumbnail only
     if the `Exif` instance already holds one
- EXIF maker notes (read-only decoding)
   * `Exif.getMakerNote()` decodes the vendor maker note of Canon, Nikon, Sony, Olympus/OM System,
     Fujifilm, Panasonic/Leica, Pentax, Casio, Apple, Samsung, Sanyo, Sigma, Ricoh, Kyocera, DJI,
     Epson, Agfa and Minolta cameras into named tags, and the decoded tags are listed when
     iterating the EXIF metadata
   * Rewriting EXIF keeps the maker note readable: offsets that vendors store relative to the
     TIFF header are adjusted when the maker note moves

Writing metadata with plain values
----------------------------------------
Every `ExifTag`, `GPSTag`, `InteropTag` and `TiffTag` knows the TIFF field type the EXIF 2.32 /
TIFF 6.0 specifications define for it (`Tag.getFieldType()`), so a field can be added from an
ordinary Java value without choosing the `FieldType` or building the right primitive array:

```java
Exif exif = new JpegExif();                      // or new TiffExif() for TIFF
exif.addField(TiffTag.ARTIST, "Jane Tester");
exif.addField(TiffTag.ORIENTATION, 6);
exif.addField(ExifTag.DATE_TIME_ORIGINAL, LocalDateTime.now());   // Date, Calendar or java.time
exif.addField(ExifTag.ISO_SPEED_RATINGS, 400);
exif.addField(ExifTag.FNUMBER, 2.8);                              // becomes the rational 14/5
exif.addField(ExifTag.EXPOSURE_TIME, "1/250");
exif.addField(ExifTag.EXPOSURE_BIAS_VALUE, -1.0 / 3);
exif.addField(ExifTag.USER_COMMENT, "Grüße");                     // ASCII/UNICODE character code added
exif.addField(GPSTag.GPS_LATITUDE_REF, "N");
exif.addField(GPSTag.GPS_LATITUDE, new double[] {52, 30, 12.5});  // degrees, minutes, seconds
exif.addField(GPSTag.GPS_ALTITUDE, 34.5);
Metadata.insertExif(in, out, exif, true);        // true: merge into the existing EXIF
```

`FieldType.coerce(Object)` documents the accepted inputs per type (numbers, primitive arrays,
lists, decimal or fraction strings, dates). The explicit `addImageField/addExifField/addGPSField/
addInteropField(tag, FieldType, value)` methods accept the same inputs. `Exif.getField(tag)` and
`Exif.removeField(tag)` look a field up or remove it in the IFD the tag belongs to.

For editing by name, `pixy.meta.edit.MetadataEditor` (1.4.0) wraps all of this: it reads an
image's metadata, takes changes by tag name in any common spelling (`DateTimeOriginal`,
`Date/Time Original`, `By-line`, `Copyright`, ...) with plain values, and writes the result back
without touching the image data:

```java
MetadataEditor editor = MetadataEditor.read(Paths.get("photo.jpg"));
editor.getExifTag("Model");                                      // "NIKON D300"
editor.getIptcTag("Keywords");                                   // ["garden", "spring"]
editor.setExifTag("Copyright", "(c) 2026 akitogo")
      .setExifTag("Date/Time Original", LocalDateTime.now())
      .setExifTag("GPSLatitude", 52.503472)                      // sets GPSLatitudeRef too
      .setIptcTag("Keywords", List.of("garden", "spring"))
      .setXmp(xmpPacket)
      .removeExifTag("Software")
      .apply(Paths.get("photo.jpg"));                            // in place, atomic
MetadataEditor.read(file).removeAll().apply(file);               // strip everything
```

Formats that cannot hold a metadata type (EXIF in PNG, IPTC in WebP) are refused with a clear
`UnsupportedOperationException`; see `MetadataEditor.writableTypes(ImageType)`.

Several changes can be applied in one call with `Metadata.insertMetadata`. For JPEG the whole
update is written in a single pass over the file (one read of the input, one write of the
output, image data copied untouched); for TIFF, PNG, GIF and WebP the single operations are
chained in memory:

```java
MetadataUpdate update = new MetadataUpdate()
    .exif(exif, true)                                            // merge into existing EXIF
    .iptc(List.of(new IPTCDataSet(IPTCApplicationTag.KEY_WORDS, "beach")), true)
    .xmp(xmpPacket)                                              // replaces an existing packet
    .iccProfile(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData())
    .remove(MetadataType.COMMENT);                               // removals run first
Metadata.insertMetadata(in, out, update);
```

IPTC strings are stored as UTF-8 and, since 1.3.0, every IPTC block PIXYMETA writes starts with
the IIM `CodedCharacterSet` (1:90) declaration for UTF-8, so Photoshop, exiftool,
metadata-extractor and other readers decode umlauts, accents and CJK text correctly. When new data
sets are merged into existing IPTC that was written without the declaration, application record
strings that are not valid UTF-8 are assumed to be Latin-1 and re-encoded.


How to compile
----------------------------------------
The project builds with Maven:

```bash
mvn clean package
```

The jar lands in `target/`. Run `mvn clean install` to make it available to other local Maven
projects. `mvn test` runs the JUnit 5 test suite under `test/` (test-scoped dependencies only;
they are not part of the published jar).

The tests cross-validate PIXYMETA against [metadata-extractor](https://github.com/drewnoakes/metadata-extractor),
an independent metadata reader used in test scope only: everything PIXYMETA writes must read back
there with the same values, and what both libraries read from the sample images must agree. The
same checks can be run over any directory of images, for example a checkout of
[metadata-extractor-images](https://github.com/drewnoakes/metadata-extractor-images):

```bash
mvn test -Dtest=CorpusCrossValidationTest -Dpixymeta.corpus=/path/to/images
```

Handling untrusted images
----------------------------------------
This library parses image metadata, so in many deployments it is handed files from end users or
the public web. As of 1.1.1 (and extended in 1.1.3) the readers are hardened against malformed and
hostile input: a corrupt file fails with an `IOException` (or the bad element is skipped) rather
than crashing the caller with an uncaught runtime exception or exhausting memory. Specifically:

- **XMP is parsed with a hardened XML reader.** DOCTYPE declarations are rejected and external
  entity and DTD resolution is disabled, so embedded XMP cannot trigger XML External Entity (XXE)
  file disclosure, server-side request forgery, or entity-expansion attacks.
- **Length and count fields are validated before allocation.** PNG chunk lengths, JPEG segment
  lengths, TIFF field counts, BMP palette sizes, ICC tag tables, EXIF thumbnail lengths, and the
  ExtendedXMP length taken from the file can no longer force a multi-gigabyte allocation or a
  `NegativeArraySizeException` from a tiny file.
- **Compressed text is bounded.** PNG `zTXt`, `iTXt`, and `iCCP` inflation stops at a fixed cap
  instead of expanding until the heap is exhausted (decompression-bomb protection).
- **The JPEG, IRB, IPTC, ICC and GIF parsers tolerate truncation.** Malformed segments and
  resource blocks are skipped instead of throwing `ArrayIndexOutOfBoundsException` and friends, and
  one bad metadata block no longer aborts reading the rest of the file.
- **Cyclic TIFF directory chains are detected** and stop, rather than looping until memory runs
  out.

Callers reading untrusted input should wrap `Metadata.readMetadata(...)` in a try/catch. As of
1.1.3 an unreadable file surfaces as an `IOException` (format rejections included), so catching
`IOException` is sufficient in normal use; catching `Exception` is still prudent as defense in
depth. See `CHANGELOG.md` for the one documented limitation (a crafted TIFF field with a very large
element count can be slow to read).

Where can I get the latest release?
-----------------------------------
This repository is a maintained fork of [dragon66/pixymeta](https://github.com/dragon66/pixymeta)
(Java 11+, SLF4J 2, bug fixes; see [CHANGELOG.md](CHANGELOG.md)). The upstream project was never
released to Maven Central and its Sonatype snapshots are no longer available.

Releases of this fork are published to Maven Central:

```xml
<dependency>
  <groupId>com.akitogo</groupId>
  <artifactId>pixymeta</artifactId>
  <version>1.4.0</version>
</dependency>
```

The only runtime dependency is `org.slf4j:slf4j-api`. To build from source and install into your
local repository instead, run `mvn clean install`.

Go to the upstream [wiki] page to see this library in action.

Suggestions? Bugs? [Open] an issue on this fork.

Credits
----------------------------------------
PIXYMETA was originally written by Wen Yu ([dragon66](https://github.com/dragon66),
yuwen_66@yahoo.com) as the metadata part of the icafe project. This fork is maintained by
[akitogo](https://www.akitogo.com).

The maker note tag names and vendor detection rules are derived from
[metadata-extractor](https://github.com/drewnoakes/metadata-extractor) by Drew Noakes and
contributors (Apache License 2.0); see [NOTICE](NOTICE).

[wiki]:https://github.com/dragon66/pixymeta/wiki
[Open]:https://github.com/akitogo/pixymeta/issues/new
