package io.github.omartelo.nfse4j.core.xml.dps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DpsXmlReaderImportacaoTest {

    /** Valida no XSD oficial 1.02 (menos a assinatura), com valor diferente em cada campo homonimo. */
    private static String nota102() throws Exception {
        try (var in = DpsXmlReaderImportacaoTest.class.getResourceAsStream("/nfse-1.02-ficticia.xml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String dps(String versao, Dps.IbsCbs ibsCbs) {
        return new DpsXmlBuilder().build(new Dps(versao, new Dps.InfDps(
            DpsIdGenerator.generate("12345678000199", "3550308", "1", 10),
            2,
            OffsetDateTime.parse("2026-01-15T10:00:00-03:00"),
            "nfse4j",
            "1",
            10,
            LocalDate.parse("2026-01-15"),
            1,
            "3550308",
            new Dps.Prestador("12345678000199", null, null, null, new Dps.RegimeTributario(1, 0)),
            new Dps.Tomador(null, "11144477735", "Fulano de Tal", null, null, null),
            new Dps.Servico("3550308", "010101", null, "Servico de teste", "123012100"),
            new Dps.Valores(new BigDecimal("250.00"), new Dps.Tributacao(1, 1, 0)),
            null,
            ibsCbs
        )));
    }

    private static String trocar(String xml, String trecho, String novo) {
        assertTrue(xml.contains(trecho), "a nota de teste nao tem " + trecho);
        return xml.replace(trecho, novo);
    }

    @Test
    void leNota102SemConfundirCamposHomonimos() throws Exception {
        Dps.InfDps inf = DpsXmlReader.readPartialForImport(nota102());

        assertEquals(1, inf.tipoAmbiente());
        assertEquals(OffsetDateTime.parse("2027-01-05T10:15:00-03:00"), inf.dataHoraEmissao());
        assertEquals("70000", inf.serie());
        assertEquals(52, inf.numero());
        assertEquals(LocalDate.parse("2027-01-04"), inf.dataCompetencia());
        assertEquals("12345678000199", inf.prestador().cnpj());
        assertEquals(
            new Dps.Tomador("98765432000188", null, "TOMADOR EXEMPLO SA",
                new Dps.Endereco("3509502", "13000003", "Rua do Tomador", "3", "Sala 3", "Bairro do Tomador"),
                "1930000003", "tomador@example.test"),
            inf.tomador());
        assertEquals(new Dps.Servico("3509502", "070201", null, "Servico de teste 1.02", "120012000"), inf.servico());
        assertEquals(new BigDecimal("1500.00"), inf.valores().valorServico());
        assertEquals(1, inf.valores().tributacao().tributacaoIssqn());
        assertEquals(2, inf.valores().tributacao().tipoRetencaoIssqn());
        assertEquals(0, inf.valores().tributacao().indicadorTotalTributos());
        assertNull(inf.ibsCbs());
    }

    @Test
    void naoBuscaCampoAusenteEmGrupoVizinho() throws Exception {
        String xml = nota102().replaceAll("(?s)<toma>.*</toma>", "");
        assertNull(DpsXmlReader.readPartialForImport(xml).tomador());

        String semContato = trocar(trocar(nota102(), "<fone>1930000003</fone>", ""),
            "<email>tomador@example.test</email>", "");
        Dps.Tomador tomador = DpsXmlReader.readPartialForImport(semContato).tomador();
        assertNull(tomador.telefone());
        assertNull(tomador.email());
    }

    @Test
    void valorDoIbsCbsNaoSubstituiOsValoresDaDps() throws Exception {
        String xml = trocar(nota102().replaceAll("(?s)<valores>\\s*<vServPrest>.*?</valores>", ""),
            "<indFinal>0</indFinal>", "<valores><vServPrest><vServ>9.00</vServ></vServPrest></valores>");

        var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.readPartialForImport(xml));

        assertTrue(ex.getMessage().contains("vServ"), ex.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"subst", "interm", "obra", "infoCompl", "cIntContrib", "dest", "IBSCBS", "emitRepres"})
    void leNota102SemUmDosGruposOpcionais(String grupo) throws Exception {
        String xml = nota102().replaceAll("(?s)<" + grupo + ">.*?</" + grupo + ">", "");

        assertEquals(DpsXmlReader.readPartialForImport(nota102()), DpsXmlReader.readPartialForImport(xml));
    }

    @Test
    void readContinuaRecusandoANota102() throws Exception {
        String xml = nota102();

        var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.read(xml));

        assertTrue(ex.getMessage().endsWith("seriam perdidos: subst, interm, cIntContrib, obra, infoCompl/xPed."),
            ex.getMessage());
    }

    @Test
    void leNota101ComIbsCbsQueOModeloNaoRepresenta() {
        String xml = trocar(dps("1.01", new Dps.IbsCbs(0, 1, "100301", 1, "000", "000001")), "</indDest>",
            "</indDest><dest><CPF>22255588846</CPF><xNome>Beltrano</xNome></dest>");

        Dps.InfDps inf = DpsXmlReader.readPartialForImport(xml);

        assertEquals("11144477735", inf.tomador().cpf());
        assertEquals(new BigDecimal("250.00"), inf.valores().valorServico());
        assertNull(inf.ibsCbs());
        assertThrows(DpsXmlException.class, () -> DpsXmlReader.read(xml));
    }

    @Test
    void nota100ComumSaiIgualADoRead() {
        String xml = dps("1.00", null);

        assertEquals(DpsXmlReader.read(xml).infDps(), DpsXmlReader.readPartialForImport(xml));
    }

    @ParameterizedTest
    @CsvSource({
        "tpAmb, <tpAmb>1</tpAmb>, 3",
        "serie, <serie>70000</serie>, 700001",
        "nDPS, <nDPS>52</nDPS>, 0",
        "nDPS, <nDPS>52</nDPS>, abc",
        "nDPS, <nDPS>52</nDPS>, 1234567890123456",
        "tpEmit, <tpEmit>1</tpEmit>, 4",
        "vServ, <vServ>1500.00</vServ>, -1.00",
        "vServ, <vServ>1500.00</vServ>, '1500,00'"
    })
    void campoEssencialAusenteOuInvalidoFalhaComONome(String campo, String elemento, String invalido) throws Exception {
        for (String novo : new String[] {"", "<" + campo + "/>", "<" + campo + ">" + invalido + "</" + campo + ">"}) {
            String xml = trocar(nota102(), elemento, novo);

            var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.readPartialForImport(xml), novo);

            assertTrue(ex.getMessage().contains(campo), ex.getMessage());
        }
    }

    @Test
    void readMantemOsPadroesParaCampoAusente() {
        String xml = dps("1.00", null).replaceAll("<nDPS>.*?</nDPS>|<tpAmb>.*?</tpAmb>", "");

        Dps lido = DpsXmlReader.read(xml);

        assertEquals(0, lido.infDps().numero());
        assertEquals(2, lido.infDps().tipoAmbiente());
    }

    @Test
    void semInfDpsFalha() {
        var ex = assertThrows(DpsXmlException.class, () -> DpsXmlReader.readPartialForImport("<NFSe/>"));

        assertNotNull(ex.getMessage());
        assertTrue(ex.getMessage().contains("infDPS"), ex.getMessage());
    }
}
