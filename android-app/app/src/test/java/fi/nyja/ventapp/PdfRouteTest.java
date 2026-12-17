package fi.nyja.ventapp;

import fi.nyja.ventapp.engine.*;
import fi.nyja.ventapp.ocr.PpOcr;
import java.util.*;
import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PdfRouteTest {
    private static byte[] sample() throws Exception {
        return Files.readAllBytes(Paths.get("../../tests/fixtures/mini_ritning.pdf"));
    }

    private static List<String> analyze(List<OcrToken> page) {
        return analyze(page,0);
    }

    private static List<String> analyze(List<OcrToken> page,int nativeCount) {
        List<OcrToken> clean=TokenCleanup.prepare(page);
        List<Room> rooms=PdfRoute.rooms(page,clean,Collections.emptyMap(),nativeCount,false);
        List<Vent> vents=ProtocolBuilder.ventsFromTokens(clean);
        if (nativeCount>0) for(Room room:rooms) System.out.println("ROOMCHECK "+room.label()+" "+room.x+" "+room.y);
        List<String> result=new ArrayList<>();
        for (ProtocolRow r:ReviewItems.split(ProtocolBuilder.pair(rooms,vents))) {
            result.add(r.room+" "+(r.exhaustName.isEmpty()?r.supplyName+" +"+r.supplyBehov:r.exhaustName+" -"+r.exhaustBehov));
        }
        Collections.sort(result);
        return result;
    }

    @Test public void routesAndCounts() throws Exception {
        PdfTextLayer.Result pdf=PdfTextLayer.read(sample());
        assertNull(pdf.error);
        List<OcrToken> page=pdf.pages.get(0);
        System.out.println("VENTCHECK plain="+pdf.direct+" rows="+analyze(page));
        assertTrue(PdfRoute.direct(false,pdf.direct.get(0),page));
        assertFalse(PdfRoute.direct(true,true,page));
        assertFalse(PdfRoute.direct(false,false,page));
        assertFalse(PdfRoute.direct(false,true,Collections.emptyList()));
        assertFalse(PdfRoute.direct(false,true,Collections.singletonList(new OcrToken("E125 WC",10,10,1))));
        List<String> rows=analyze(page);
        assertEquals(5,rows.size());
        assertEquals(2,Collections.frequency(rows,"E125 WC kso -20.0"));
        assertTrue(rows.contains("E125 WC kts +20.0"));
        assertEquals(2,Collections.frequency(rows,"E102 AULA eagle +45.0"));
    }

    @Test public void mixedPagesKeepOcr() throws Exception {
        try (com.tom_roush.pdfbox.pdmodel.PDDocument doc=com.tom_roush.pdfbox.pdmodel.PDDocument.load(sample())) {
            try (com.tom_roush.pdfbox.pdmodel.PDPageContentStream stream=
                    new com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc,doc.getPage(0),
                        com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND,true)) {
                stream.moveTo(10,20);
                stream.curveTo(15,25,25,30,30,50);
                stream.stroke();
            }
            java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
            doc.save(data);
            PdfTextLayer.Result mixed=PdfTextLayer.read(data.toByteArray());
            assertNull(mixed.error);
            assertFalse(mixed.direct.get(0));
        }
    }

    @Test public void compareOnHost() throws Exception {
        Path raster=Paths.get("build/vent-fixture.ppm");
        org.junit.Assume.assumeTrue(Files.exists(raster));
        byte[] pdf=sample();
        byte[] image=Files.readAllBytes(raster);
        int startOfPixels=0;
        for(int lines=0;lines<3;) if(image[startOfPixels++]=='\n') lines++;
        String[] header=new String(image,0,startOfPixels,java.nio.charset.StandardCharsets.US_ASCII).trim().split("\\s+");
        assertEquals("P6",header[0]);
        int width=Integer.parseInt(header[1]),height=Integer.parseInt(header[2]);
        assertEquals(width*height*3,image.length-startOfPixels);
        Path assets=Paths.get("src/main/assets/ocr");
        try (PpOcr ocr=new PpOcr(Files.readAllBytes(assets.resolve("det.onnx")),
                Files.readAllBytes(assets.resolve("rec.onnx")),Files.newInputStream(assets.resolve("ppocr_keys.txt")))) {
            for (int pass=0;pass<4;pass++) {
                long start=System.nanoTime();
                PdfTextLayer.Result parsed=PdfTextLayer.read(pdf);
                List<OcrToken> nativePage=parsed.pages.get(0);
                boolean direct=PdfRoute.direct(false,parsed.direct.get(0),nativePage);
                List<String> fast=analyze(nativePage);
                long directTime=System.nanoTime()-start;
                start=System.nanoTime();
                List<OcrToken> all=new ArrayList<>(PdfTextLayer.read(pdf).pages.get(0));
                int calls=0;
                for (int y=0;y<height;y+=722) {
                    for (int x=0;x<width;x+=722) {
                        int w=Math.min(1152,width-x),h=Math.min(1152,height-y);
                        int[] tile=new int[w*h];
                        for(int j=0;j<h;j++) for(int i=0;i<w;i++) {
                            int pos=startOfPixels+3*((y+j)*width+x+i);
                            tile[j*w+i]=0xff000000|((image[pos]&255)<<16)|((image[pos+1]&255)<<8)|(image[pos+2]&255);
                        }
                        int dark=0, step=Math.max(2,Math.min(w,h)/120);
                        for (int j=0;j<h;j+=step) for(int i=0;i<w;i+=step)
                            if ((tile[j*w+i]&255)<210) dark++;
                        if (dark>=2) for(int angle:new int[]{0,90,270,180}) {
                            int rw=angle%180==0?w:h,rh=angle%180==0?h:w;
                            int[] px=new int[w*h];
                            for(int j=0;j<h;j++) for(int i=0;i<w;i++) {
                                int dest=angle==0?j*w+i:angle==90?i*h+h-1-j:
                                    angle==180?w*h-1-j*w-i:(w-1-i)*h+j;
                                px[dest]=tile[j*w+i];
                            }
                            calls++;
                            for(OcrToken t:ocr.readPixels(px,rw,rh,0,0,1)) {
                                double[] pos=OcrGeometry.unmapClockwise(t.x,t.y,w,h,angle);
                                all.add(new OcrToken(t.text,(x+pos[0])*.24,(y+pos[1])*.24,t.confidence,t.w*.24,t.h*.24));
                            }
                        }
                        if(x+w==width) break;
                    }
                    if(y+1152>=height) break;
                }
                List<String> full=analyze(all);
                long fullTime=System.nanoTime()-start;
                List<String> protectedRows=analyze(all,nativePage.size());
                System.out.println("VENTCHECK protected="+protectedRows);
                System.out.println("VENTCHECK pass="+pass+" direct="+direct+" directMs="+directTime/1e6+
                        " fullMs="+fullTime/1e6+" calls="+calls+" fast="+fast+" full="+full);
                assertEquals(fast,protectedRows);
            }
        }
    }
}
