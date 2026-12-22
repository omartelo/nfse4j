package io.github.omartelo.nfse4j.danfse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/** Campos que o leiaute 1.02 moveu: dest para infDPS, CST e cClassTrib para IBSCBS/valores/trib. */
class Leiaute102Test {

    private static String nota102() throws Exception {
        try (var in = Leiaute102Test.class.getResourceAsStream("/nfse-exemplo-ibscbs.xml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                .replace("versao=\"1.01\"", "versao=\"1.02\"")
                .replace("</toma>", "</toma><indDest>1</indDest><dest><CPF>11144477735</CPF>"
                    + "<xNome>DESTINATARIO FICTICIO</xNome></dest>")
                .replace("</infDPS>", "<IBSCBS><cIndOp>050101</cIndOp><valores><trib><CST>200</CST>"
                    + "<cClassTrib>200001</cClassTrib><gIBSCBS><gTribRegular><CSTReg>000</CSTReg>"
                    + "<cClassTribReg>000001</cClassTribReg></gTribRegular></gIBSCBS></trib></valores></IBSCBS>"
                    + "</infDPS>");
        }
    }

    @Test
    void leDestinatarioECstDaPosicaoNova() throws Exception {
        Danfse danfse = NfseXmlReader.read(nota102());

        assertEquals("11144477735", danfse.destinatario().cpf());
        assertEquals("DESTINATARIO FICTICIO", danfse.destinatario().nome());
        assertEquals("200", danfse.ibsCbs().cst());
        assertEquals("200001", danfse.ibsCbs().classificacaoTributaria());
    }

    @Test
    void pdfMostraDestinatarioECst() throws Exception {
        try (PDDocument doc = PDDocument.load(new ByteArrayInputStream(DanfseGenerator.gerarPdf(nota102(), false)))) {
            String texto = new PDFTextStripper().getText(doc);

            assertTrue(texto.contains("DESTINATARIO FICTICIO"), texto);
            assertTrue(texto.contains("200001"), texto);
            assertFalse(texto.contains("DESTINATÁRIO DA OPERAÇÃO NÃO IDENTIFICADO"), texto);
        }
    }
}
