package io.github.omartelo.nfse4j.core.xml.dps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.omartelo.nfse4j.core.certificate.CertificadoA1;
import io.github.omartelo.nfse4j.core.certificate.TestPkcs12Factory;
import io.github.omartelo.nfse4j.core.xml.XmlSchemaValidator;
import io.github.omartelo.nfse4j.core.xml.XmlSigner;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class DpsIbsCbsTest {
    // Codigos so para exercitar o formato do XSD; nao sao orientacao fiscal.
    private static final Dps.IbsCbs IBS_CBS = new Dps.IbsCbs(0, 1, "100301", 0, "000", "000001");
    private static final String XML_IBS_CBS = "<IBSCBS><finNFSe>0</finNFSe><indFinal>1</indFinal>"
        + "<cIndOp>100301</cIndOp><indDest>0</indDest><valores><trib><gIBSCBS><CST>000</CST>"
        + "<cClassTrib>000001</cClassTrib></gIBSCBS></trib></valores></IBSCBS>";
    // XML gerado pela 0.7.0, antes de o modelo ter o grupo IBSCBS.
    private static final String XML_DA_0_7_0 = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?><DPS versao=\"1.01\" xmlns=\"http://www.sped.faze"
        + "nda.gov.br/nfse\">"
        + "<infDPS Id=\"DPS312980621234567800019570000000000000000025\"><tpAmb>2</tpAmb><dhEmi>2026-06-09T12:46:3"
        + "6-03:00</dhEmi><verAplic>nfse-nacional-kit</verAplic><serie>70000</serie><nDPS>25</nDPS><dCompet>202"
        + "6-05-22</dCompet><tpEmit>1</tpEmit><cLocEmi>3129806</cLocEmi>"
        + "<subst><chSubstda>31129806212345678000195000000000000026061234567890</chSubstda><cMotivo>99</cMotivo"
        + "></subst>"
        + "<prest><CNPJ>12345678000195</CNPJ><fone>31999999999</fone><email>prestador@example.test</email><regT"
        + "rib><opSimpNac>2</opSimpNac><regEspTrib>0</regEspTrib></regTrib></prest>"
        + "<toma><CNPJ>98765432000198</CNPJ><xNome>TOMADOR EXEMPLO LTDA</xNome><end><endNac><cMun>3129806</cMun"
        + "><CEP>32432025</CEP></endNac><xLgr>RUA EXEMPLO</xLgr><nro>01</nro><xBairro>CENTRO</xBairro></end></t"
        + "oma>"
        + "<serv><locPrest><cLocPrestacao>3129806</cLocPrestacao></locPrest><cServ><cTribNac>141001</cTribNac><"
        + "xDescServ>Servico de lavanderia conforme pedido de teste</xDescServ><cNBS>120013100</cNBS></cServ><i"
        + "nfoCompl><xInfComp>Pedido de teste</xInfComp></infoCompl></serv>"
        + "<valores><vServPrest><vServ>442.00</vServ></vServPrest><vDescCondIncond><vDescIncond>10.00</vDescInc"
        + "ond></vDescCondIncond><trib><tribMun><tribISSQN>1</tribISSQN><tpRetISSQN>1</tpRetISSQN></tribMun><to"
        + "tTrib><indTotTrib>0</indTotTrib></totTrib></trib></valores></infDPS></DPS>";

    @TempDir
    Path tempDir;

    @Test
    void semIbsCbsOXmlContinuaIdenticoAoDa070() {
        assertEquals(XML_DA_0_7_0, new DpsXmlBuilder().build(new Dps("1.01", infDpsPeloConstrutorDa070())));
    }

    @Test
    void geraIbsCbsDepoisDeValoresSemMudarOResto() {
        assertEquals(XML_DA_0_7_0.replace("</infDPS>", XML_IBS_CBS + "</infDPS>"),
            new DpsXmlBuilder().build(dps("1.01", IBS_CBS)));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, 1})
    void dpsComIbsCbsAssinadaPassaNoXsd(Integer consumoPessoal) throws Exception {
        var ibsCbs = new Dps.IbsCbs(0, consumoPessoal, "100301", 1, "000", "000001");

        String xml = XmlSigner.signInfDps(new DpsXmlBuilder().build(dps("1.01", ibsCbs)), certificado());

        assertEquals(List.of(), XmlSchemaValidator.validarDps(xml));
        assertEquals(consumoPessoal != null, xml.contains("<indFinal>"), xml);
    }

    @Test
    void trocarAmbienteMantemIbsCbs() {
        assertEquals(IBS_CBS, dps("1.01", IBS_CBS).infDps().withTipoAmbiente(1).ibsCbs());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.00", "1.02", ""})
    void recusaIbsCbsEmOutraVersao(String versao) {
        var ex = assertThrows(IllegalArgumentException.class, () -> dps(versao, IBS_CBS));

        assertTrue(ex.getMessage().contains("exige versao 1.01 na DPS (recebido: " + versao + ")"), ex.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
        "finNFSe,,1,100301,0,000,000001",
        "finNFSe,1,1,100301,0,000,000001",
        "indFinal,0,2,100301,0,000,000001",
        "cIndOp,0,1,,0,000,000001",
        "cIndOp,0,1,10030,0,000,000001",
        "indDest,0,1,100301,,000,000001",
        "indDest,0,1,100301,2,000,000001",
        "CST,0,1,100301,0,,000001",
        "CST,0,1,100301,0,00A,000001",
        "cClassTrib,0,1,100301,0,000,",
        "cClassTrib,0,1,100301,0,000,0000011"
    })
    void recusaCampoAusenteOuForaDoDominio(String campo, Integer finalidade, Integer consumoPessoal, String cIndOp,
                                           Integer indDest, String cst, String cClassTrib) {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> new Dps.IbsCbs(finalidade, consumoPessoal, cIndOp, indDest, cst, cClassTrib));

        assertTrue(ex.getMessage().contains("(" + campo + ")"), ex.getMessage());
    }

    @Test
    void leDeVoltaEReemiteComIbsCbs() {
        Dps lido = DpsXmlReader.read(xmlLegivelComIbsCbs());
        assertEquals(IBS_CBS, lido.infDps().ibsCbs());

        Dps reemitida = DpsReemissao.reemitir(lido,
            new DpsReemissao.Overrides(26L, null, null, null, new BigDecimal("500.00"), null, null));
        assertTrue(new DpsXmlBuilder().build(reemitida).contains(XML_IBS_CBS + "</infDPS>"));
    }

    @Test
    void reemissaoTrocandoAVersaoDeExemploComIbsCbsFalha() {
        Dps lido = DpsXmlReader.read(xmlLegivelComIbsCbs());

        assertThrows(IllegalArgumentException.class, () -> DpsReemissao.reemitir(lido,
            new DpsReemissao.Overrides(26L, null, null, null, null, null, "1.00")));
    }

    @ParameterizedTest
    @CsvSource({
        "tpOper, <indDest>, <tpOper>1</tpOper><indDest>",
        "gRefNFSe, <indDest>, <gRefNFSe><refNFSe>1</refNFSe></gRefNFSe><indDest>",
        "tpEnteGov, <indDest>, <tpEnteGov>1</tpEnteGov><indDest>",
        "dest, </indDest>, </indDest><dest><CPF>11144477735</CPF><xNome>Fulano</xNome></dest>",
        "imovel, </indDest>, </indDest><imovel><cCIB>12345678</cCIB></imovel>",
        "gReeRepRes, <trib><gIBSCBS>, <gReeRepRes><documentos/></gReeRepRes><trib><gIBSCBS>",
        "cCredPres, </cClassTrib>, </cClassTrib><cCredPres>01</cCredPres>",
        "gTribRegular, </cClassTrib>, </cClassTrib><gTribRegular><CSTReg>000</CSTReg></gTribRegular>",
        "gDif, </cClassTrib>, </cClassTrib><gDif><pDifUF>1.00</pDifUF></gDif>",
        "campoNovo, <indDest>, <campoNovo>1</campoNovo><indDest>"
    })
    void leituraRecusaCampoDoIbsCbsQueOModeloNaoRepresenta(String campo, String ancora, String substituto) {
        String xml = xmlLegivelComIbsCbs().replace(ancora, substituto);

        var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.read(xml));

        assertTrue(ex.getMessage().endsWith("seriam perdidos: IBSCBS/" + campo + "."), ex.getMessage());
    }

    @Test
    void leituraSemCampoObrigatorioDizQualFalta() {
        String xml = xmlLegivelComIbsCbs().replace("<cIndOp>100301</cIndOp>", "");

        var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.read(xml));

        assertTrue(ex.getMessage().contains("cIndOp"), ex.getMessage());
    }

    @Test
    void leituraDeIbsCbsEmDps100Falha() {
        String xml = xmlLegivelComIbsCbs().replace("versao=\"1.01\"", "versao=\"1.00\"");

        var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.read(xml));

        assertTrue(ex.getMessage().contains("exige versao 1.01"), ex.getMessage());
    }

    private CertificadoA1 certificado() throws Exception {
        Path certificatePath = tempDir.resolve("certificado-teste.p12");
        TestPkcs12Factory.create(certificatePath, TestPkcs12Factory.SENHA, "nfse-test", "12345678000195");
        return CertificadoA1.fromFile(certificatePath, TestPkcs12Factory.SENHA);
    }

    /** O leitor recusa subst, e a troca de valor recusa desconto em R$: os dois saem do exemplo. */
    private static String xmlLegivelComIbsCbs() {
        return new DpsXmlBuilder().build(dps("1.01", IBS_CBS))
            .replaceAll("<subst>.*</subst>", "")
            .replaceAll("<vDescCondIncond>.*</vDescCondIncond>", "");
    }

    private static Dps dps(String versao, Dps.IbsCbs ibsCbs) {
        Dps.InfDps base = infDpsPeloConstrutorDa070();
        return new Dps(versao, new Dps.InfDps(
            base.id(), base.tipoAmbiente(), base.dataHoraEmissao(), base.versaoAplicativo(), base.serie(),
            base.numero(), base.dataCompetencia(), base.tipoEmitente(), base.codigoLocalEmissao(), base.prestador(),
            base.tomador(), base.servico(), base.valores(), base.substituicao(), ibsCbs));
    }

    private static Dps.InfDps infDpsPeloConstrutorDa070() {
        return new Dps.InfDps(
            DpsIdGenerator.generate("12345678000195", "3129806", "70000", 25),
            2,
            OffsetDateTime.parse("2026-06-09T12:46:36-03:00"),
            "nfse-nacional-kit",
            "70000",
            25,
            LocalDate.parse("2026-05-22"),
            1,
            "3129806",
            new Dps.Prestador("12345678000195", null, "31999999999", "prestador@example.test",
                new Dps.RegimeTributario(2, 0)),
            new Dps.Tomador("98765432000198", null, "TOMADOR EXEMPLO LTDA",
                new Dps.Endereco("3129806", "32432025", "RUA EXEMPLO", "01", null, "CENTRO"), null, null),
            new Dps.Servico("3129806", "141001", null, "Servico de lavanderia conforme pedido de teste",
                "120013100", new Dps.InformacoesComplementares("Pedido de teste")),
            new Dps.Valores(new BigDecimal("442.00"), new Dps.Tributacao(1, 1, 0), null,
                new Dps.Descontos(new BigDecimal("10.00"), null), null),
            new Dps.Substituicao("31129806212345678000195000000000000026061234567890", "99", null)
        );
    }
}
