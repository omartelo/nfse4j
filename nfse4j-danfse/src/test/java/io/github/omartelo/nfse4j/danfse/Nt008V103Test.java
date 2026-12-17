package io.github.omartelo.nfse4j.danfse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/**
 * Mudancas da NT 008 v1.03 (02/12/2026) e v1.03.01 (15/12/2026) no DANFSe Padrao: campos do
 * Simples Nacional (prestador, servico e bloco proprio), formula corrigida do Total de Ajustes do
 * ISSQN, Ajustes da Base de Calculo do IBS/CBS, Valor Liquido + IBS/CBS sem o grupo IBSCBS,
 * Informacoes Complementares de obra e imovel e titulo "DANFSe v2.1". As tags novas vem do leiaute
 * da NT 009 v1.02; o leiaute 1.01 em producao continua lido como antes.
 */
class Nt008V103Test {

    private static String completo() throws Exception {
        try (var in = Nt008V103Test.class.getResourceAsStream("/nfse-exemplo-completo.xml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String textoPdf(String xml) throws Exception {
        byte[] pdf = DanfseGenerator.gerarPdf(xml, false);
        try (PDDocument doc = PDDocument.load(new ByteArrayInputStream(pdf))) {
            assertEquals(1, doc.getNumberOfPages(), "DANFSe deve ter pagina unica (NT 008, item 2.2)");
            return new PDFTextStripper().getText(doc);
        }
    }

    /** Troca o leiaute 1.01 de deducoes (vDedRed/vDR e vCalcDR) pelo da NT 009 (vAjusteBC). */
    private static String completoComAjustesNt009(String ajusteDps, String ajusteCalculado) throws Exception {
        return completo()
            .replaceAll("(?s)<vDedRed>.*?</vDedRed>",
                "<vAjusteBC><vAjusteBCISSQN>" + ajusteDps + "</vAjusteBCISSQN></vAjusteBC>")
            .replace("<vCalcDR>10.00</vCalcDR>",
                "<vCalcAjusteBCISSQN>" + ajusteCalculado + "</vCalcAjusteBCISSQN>");
    }

    // ---- cabecalho (2.4.3) ----

    @Test
    void tituloDoDanfsePadraoEhV21() throws Exception {
        String texto = textoPdf(NfseXmlReaderTest.xmlExemplo());
        assertTrue(texto.contains("DANFSe v2.1"), "titulo do cabecalho na v1.03");
        assertFalse(texto.contains("DANFSe v2.0"));
    }

    // ---- Total de Ajustes do ISSQN (v1.03.01) ----

    @Test
    void totalDeAjustesSomaAjusteDaDpsEAjusteCalculadoDoIssqn() throws Exception {
        // v1.03.01: vAjusteBC/vAjusteBCISSQN (DPS) + vCalcAjusteBCISSQN (NFS-e).
        String xml = completoComAjustesNt009("7.00", "3.00");
        Danfse.TributacaoMunicipal t = NfseXmlReader.read(xml).tributacaoMunicipal();
        assertEquals(0, t.totalDeducoesReducoes().compareTo(new BigDecimal("10.00")));
    }

    @Test
    void totalDeAjustesNaoSomaOAjusteDoIbsCbs() throws Exception {
        // A v1.03 incluia o vCalcAjusteBCIBSCBS; a v1.03.01 corrigiu: ele e ajuste do IBS/CBS.
        String xml = completoComAjustesNt009("7.00", "3.00").replace("<DPS ", "<IBSCBS><valores>"
            + "<vBC>100.00</vBC><vCalcAjusteBCIBSCBS>50.00</vCalcAjusteBCIBSCBS></valores></IBSCBS><DPS ");
        Danfse d = NfseXmlReader.read(xml);
        assertEquals(0, d.tributacaoMunicipal().totalDeducoesReducoes().compareTo(new BigDecimal("10.00")));
    }

    @Test
    void totalDeAjustesComSoUmaDasParcelas() throws Exception {
        String xml = completo()
            .replaceAll("(?s)<vDedRed>.*?</vDedRed>", "")
            .replace("<vCalcDR>10.00</vCalcDR>", "<vCalcAjusteBCISSQN>4.50</vCalcAjusteBCISSQN>");
        assertEquals(0, NfseXmlReader.read(xml).tributacaoMunicipal().totalDeducoesReducoes()
            .compareTo(new BigDecimal("4.50")));
    }

    @Test
    void leiaute101ContinuaUsandoVdrEVcalcReeRepRes() throws Exception {
        // Sem tags da NT 009 vale a regra da v1.02: vDR ou vCalcDR + vCalcReeRepRes, este lido de
        // infNFSe/IBSCBS/valores, onde o XSD v1.01 o define (TCRTCValoresIBSCBS).
        String xml = completo().replace("<DPS ", "<IBSCBS><valores><vBC>100.00</vBC>"
            + "<vCalcReeRepRes>2.00</vCalcReeRepRes></valores></IBSCBS><DPS ");
        assertEquals(0, NfseXmlReader.read(xml).tributacaoMunicipal().totalDeducoesReducoes()
            .compareTo(new BigDecimal("12.00")));
    }

    @Test
    void rotuloDoCampoEhTotalDeAjustes() throws Exception {
        String texto = textoPdf(completoComAjustesNt009("7.00", "3.00"));
        assertTrue(texto.contains("Total de Ajustes (Deduções/Reduções)"), "rotulo da v1.03");
        assertTrue(texto.contains("R$ 10,00"));
    }

    @Test
    void calculoDoBmAceitaOVcalcBmDoGrupoBmDaDps() throws Exception {
        String xml = completo().replace("<vCalcBM>5.00</vCalcBM>", "")
            .replace("</tribMun>", "<BM><vCalcBM>6.00</vCalcBM></BM></tribMun>");
        assertEquals(0, NfseXmlReader.read(xml).tributacaoMunicipal().calculoBeneficioMunicipal()
            .compareTo(new BigDecimal("6.00")));
    }

    // ---- Ajustes da Base de Calculo do IBS/CBS ----

    @Test
    void ajustesDaBaseDoIbsCbsUsamVcalcAjusteBcIbsCbsEComercioExteriorSemSinal() throws Exception {
        // vDescIncond 10 + vCalcAjusteBCIBSCBS 5 + vISSQN 4,80 + vPis 1,63 + vCofins 7,50
        // + vAjusteBCIBSCBSComExt (-40) = -11,07 -> impresso sem sinal: 11,07.
        String xml = completo()
            .replaceAll("(?s)<vDedRed>.*?</vDedRed>",
                "<vAjusteBC><vAjusteBCIBSCBSComExt>-40.00</vAjusteBCIBSCBSComExt></vAjusteBC>")
            .replace("<DPS ", "<IBSCBS><valores><vBC>100.00</vBC>"
                + "<vCalcAjusteBCIBSCBS>5.00</vCalcAjusteBCIBSCBS></valores></IBSCBS><DPS ");
        Danfse.IbsCbs ibs = NfseXmlReader.read(xml).ibsCbs();
        assertEquals(0, ibs.exclusoesReducoesBase().compareTo(new BigDecimal("11.07")));
    }

    @Test
    void rotulosDoBlocoIbsCbsFalamEmAjustes() throws Exception {
        String texto = textoPdf(completo());
        assertTrue(texto.contains("Ajustes da Base de Cálculo"));
        assertTrue(texto.contains("Base de Cálculo Após Ajustes"));
    }

    // ---- Simples Nacional: prestador (2.1.3) e servico (2.1.7) ----

    @Test
    void leRegimeDeApuracaoDoIbsCbsPeloSnEOpcaoPendente() throws Exception {
        String xml = NfseXmlReaderTest.xmlExemplo()
            .replace("<opSimpNac>3</opSimpNac>", "<opSimpNac>4</opSimpNac>")
            .replace("<regApTribSN>1</regApTribSN>",
                "<regApTribSN>1</regApTribSN><regApIBSCBSSN>2</regApIBSCBSSN>");
        Danfse.Pessoa p = NfseXmlReader.read(xml).prestador();
        assertEquals("Optante - Opção Pendente", p.regimeSimplesNacional());
        assertEquals("CBS apurada pelo SN e IBS pelo regime regular", p.regimeApuracaoIbsCbsSimplesNacional());
        assertTrue(textoPdf(xml).contains("Reg. Apur. Tributária pelo SN para IBS/CBS"));
    }

    @Test
    void codigoDaAtividadeDoSimplesNacionalSaiNoServico() throws Exception {
        String xml = NfseXmlReaderTest.xmlExemplo()
            .replace("<cTribMun>001</cTribMun>", "<cTribMun>001</cTribMun><cAtvSN>14</cAtvSN>");
        assertEquals("14 - Serviços - Anexo IV", NfseXmlReader.read(xml).servico().atividadeSimplesNacional());
        String texto = textoPdf(xml);
        assertTrue(texto.contains("Código da Atividade do Simples Nacional"));
        assertTrue(texto.contains("14 - Serviços - Anexo IV"));
    }

    @Test
    void linhaDaAtividadeDoSnSomeQuandoOXmlNaoTraz() throws Exception {
        // Nota 6: linha suprimivel quando o unico campo dela esta vazio.
        assertFalse(textoPdf(NfseXmlReaderTest.xmlExemplo()).contains("Código da Atividade do Simples Nacional"));
    }

    // ---- bloco Simples Nacional (2.1.11) ----

    @Test
    void leReceitaBrutaEComposicaoDoIbsCbsNoSimplesNacional() throws Exception {
        String xml = NfseXmlReaderTest.xmlExemplo().replace("<DPS ",
            "<IBSCBS><valores><vBC>250.00</vBC><vReceitaBrutaSN>250.00</vReceitaBrutaSN></valores>"
            + "<totCIBS><vTotNF>250.00</vTotNF><gTribSN><pIBSSN>0.10</pIBSSN><vIBSSN>0.25</vIBSSN>"
            + "<pCBSSN>0.90</pCBSSN><vCBSSN>2.25</vCBSSN></gTribSN></totCIBS></IBSCBS><DPS ");
        Danfse.SimplesNacional sn = NfseXmlReader.read(xml).simplesNacional();
        assertEquals(0, sn.receitaBruta().compareTo(new BigDecimal("250.00")));
        assertEquals(0, sn.aliquotaIbs().compareTo(new BigDecimal("0.10")));
        assertEquals(0, sn.valorIbs().compareTo(new BigDecimal("0.25")));
        assertEquals(0, sn.aliquotaCbs().compareTo(new BigDecimal("0.90")));
        assertEquals(0, sn.valorCbs().compareTo(new BigDecimal("2.25")));

        String texto = textoPdf(xml);
        assertTrue(texto.contains("SIMPLES NACIONAL"));
        assertTrue(texto.contains("Receita Bruta no Simples Nacional"));
        assertTrue(texto.contains("Valor Apurado da CBS no Simples Nacional"));
        assertTrue(texto.contains("R$ 2,25"));
    }

    @Test
    void blocoDoSimplesNacionalSaiComTracoParaOptanteNoLeiaute101() throws Exception {
        // Optante (opSimpNac 3) sem as tags novas: bloco presente, campos com "-" (Nota 13), e a
        // linha de aliquotas/valores suprimida por estar inteira vazia (Nota 6).
        Danfse.SimplesNacional sn = NfseXmlReader.read(NfseXmlReaderTest.xmlExemplo()).simplesNacional();
        assertNotNull(sn);
        assertNull(sn.receitaBruta());
        String texto = textoPdf(NfseXmlReaderTest.xmlExemplo());
        assertTrue(texto.contains("Receita Bruta no Simples Nacional"));
        assertFalse(texto.contains("Alíq. Total do IBS no Simples Nacional"));
    }

    @Test
    void blocoDoSimplesNacionalSomeParaNaoOptante() throws Exception {
        // Nota 5: o exemplo completo e de prestador nao optante (opSimpNac 1).
        assertNull(NfseXmlReader.read(completo()).simplesNacional());
        assertFalse(textoPdf(completo()).contains("Receita Bruta no Simples Nacional"));
    }

    @Test
    void totaisAproximadosDoOptanteUsamOTextoDaNota12() throws Exception {
        String texto = textoPdf(NfseXmlReaderTest.xmlExemplo());
        assertTrue(texto.contains("Alíquota no Simples Nacional: 6,00%"), texto);
    }

    // ---- Valor Total (2.1.12) ----

    @Test
    void valorLiquidoComIbsCbsRefleteVliqSemGrupoIbsCbsNaDps() throws Exception {
        Danfse d = NfseXmlReader.read(NfseXmlReaderTest.xmlExemplo());
        assertEquals(0, d.valores().valorLiquidoComIbsCbs().compareTo(new BigDecimal("250.00")));
    }

    @Test
    void valorLiquidoComIbsCbsUsaVtotNfQuandoHaIbsCbs() throws Exception {
        try (var in = Nt008V103Test.class.getResourceAsStream("/nfse-exemplo-ibscbs.xml")) {
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                .replace("</totCIBS>", "<vTotNF>1180.00</vTotNF></totCIBS>");
            Danfse d = NfseXmlReader.read(xml);
            assertEquals(0, d.valores().valorLiquidoComIbsCbs().compareTo(new BigDecimal("1180.00")));
        }
    }

    // ---- Identificacao: finalidade ----

    @Test
    void finalidadeLidaDeInfDpsComoNaV103() throws Exception {
        String xml = NfseXmlReaderTest.xmlExemplo().replace("<tpEmit>1</tpEmit>",
            "<tpEmit>1</tpEmit><finNFSe>0</finNFSe>");
        assertEquals("NFS-e regular", NfseXmlReader.read(xml).identificacao().finalidade());
    }

    // ---- Informacoes Complementares (2.1.13, Notas 9 e 10) ----

    @Test
    void dadosDeObraEImovelSaemComOsPrefixosDasNotas9e10() throws Exception {
        String xml = NfseXmlReaderTest.xmlExemplo()
            .replace("</serv>", "<obra><cObra>OBRA-77</cObra><cCIB>CIB-OBRA</cCIB>"
                + "<end><CEP>01001000</CEP></end></obra></serv>")
            .replace("</infDPS>", "<IBSCBS><imovel><cCIB>CIB-IMOVEL</cCIB><inscImobFisc>555</inscImobFisc>"
                + "</imovel></IBSCBS></infDPS>");
        String info = NfseXmlReader.read(xml).informacoesComplementares();
        assertTrue(info.contains("Inf. Obra - Cód. Obra: OBRA-77"), info);
        assertTrue(info.contains("Inf. Obra - CIB: CIB-OBRA"), info);
        assertTrue(info.contains("Inf. Obra - CEP: 01001000"), info);
        assertTrue(info.contains("Inf. Imóvel - CIB: CIB-IMOVEL"), info);
        assertTrue(info.contains("Insc. Imob.: 555"), info);
        assertTrue(info.indexOf("Inf. Obra -") < info.indexOf("Inf. Imóvel -"), info);
        assertTrue(info.indexOf("Inf. Imóvel -") < info.indexOf("Insc. Imob.:"), info);
    }

    @Test
    void xInfCompEncurtaParaPreservarOsDemaisCampos() throws Exception {
        // Item 2.4.5: so o xInfComp e abreviado; os demais campos saem completos.
        String longo = "palavra ".repeat(300).trim();
        String xml = NfseXmlReaderTest.xmlExemplo().replace("</serv>",
            "<infoCompl><idDocTec>DOC-FINAL</idDocTec><xInfComp>" + longo + "</xInfComp></infoCompl></serv>");
        String info = NfseXmlReader.read(xml).informacoesComplementares();
        assertTrue(info.length() <= NfseXmlReader.LIMITE_INFORMACOES_COMPLEMENTARES, "tamanho " + info.length());
        assertTrue(info.startsWith("Inf. Cont.: palavra"), info);
        assertTrue(info.contains("... | Doc. Tec.: DOC-FINAL"), "Doc. Tec. completo depois do corte");
    }
}
