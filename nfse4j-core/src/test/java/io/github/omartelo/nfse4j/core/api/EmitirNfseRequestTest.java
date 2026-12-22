package io.github.omartelo.nfse4j.core.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.omartelo.nfse4j.core.api.EmitirNfseRequest.IbsCbsRequest;
import io.github.omartelo.nfse4j.core.api.EmitirNfseRequest.PrestadorRequest;
import io.github.omartelo.nfse4j.core.api.EmitirNfseRequest.ServicoRequest;
import io.github.omartelo.nfse4j.core.api.EmitirNfseRequest.SubstituicaoRequest;
import io.github.omartelo.nfse4j.core.api.EmitirNfseRequest.TomadorRequest;
import io.github.omartelo.nfse4j.core.api.EmitirNfseRequest.TributacaoRequest;
import io.github.omartelo.nfse4j.core.xml.dps.Dps;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class EmitirNfseRequestTest {

    private static EmitirNfseRequest valida() {
        return new EmitirNfseRequest(
            null, "3550308", "00900", 5L, null, new BigDecimal("100.00"),
            new PrestadorRequest("12345678000199", null, null, null, null, 2, null, 0),
            new TomadorRequest(null, "11144477735", "Fulano", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "Servico de teste", null),
            new TributacaoRequest(1, 1, 0, null));
    }

    @Test
    void mapeiaCamposBasicosEDefaults() {
        Dps dps = valida().toDps("99999999000191");

        assertEquals("1.00", dps.versao());
        assertEquals("3550308", dps.infDps().codigoLocalEmissao());
        assertEquals("00900", dps.infDps().serie());
        assertEquals(5, dps.infDps().numero());
        assertEquals("12345678000199", dps.infDps().prestador().cnpj());
        assertEquals("11144477735", dps.infDps().tomador().cpf());
        assertEquals(0, dps.infDps().valores().valorServico().compareTo(new BigDecimal("100.00")));
    }

    @Test
    void tomadorSemEnderecoFicaSemEndereco() {
        Dps dps = valida().toDps("99999999000191");
        assertNull(dps.infDps().tomador().endereco());
    }

    @Test
    void prestadorNuloHerdaDocumentoDoCertificadoEOpcaoSimplesPadrao() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", null, 1L, null, new BigDecimal("10.00"),
            null,
            new TomadorRequest(null, "11144477735", "Fulano", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, 0, null));

        Dps dps = req.toDps("99999999000191");

        assertEquals("99999999000191", dps.infDps().prestador().cnpj());
        assertEquals(2, dps.infDps().prestador().regimeTributario().opcaoSimplesNacional());
        assertEquals("1", dps.infDps().serie());
    }

    @Test
    void certificadoComCnpjAlfanumericoFalhaNaMontagemDaDps() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", null, 1L, null, new BigDecimal("10.00"),
            null,
            new TomadorRequest(null, "11144477735", "Fulano", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, 0, null));

        IllegalArgumentException erro = assertThrows(IllegalArgumentException.class, () -> req.toDps("12ABC34501DE35"));

        assertEquals("CNPJ alfanumérico ainda não é aceito pelo leiaute da NFS-e Nacional (TSCNPJ [0-9]{14}, XSD v1.01): 12ABC34501DE35", erro.getMessage());
    }

    @Test
    void numeroNuloFalha() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", "1", null, null, new BigDecimal("10.00"),
            null,
            new TomadorRequest(null, "1", "x", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, 0, null));
        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("numero"));
    }

    @Test
    void numeroZeroOuNegativoFalha() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", "1", 0L, null, new BigDecimal("10.00"),
            null,
            new TomadorRequest(null, "1", "x", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, 0, null));
        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("maior que zero"));
    }

    @Test
    void meEppComIndicadorTotalTributosFalha() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", "1", 1L, null, new BigDecimal("10.00"),
            new PrestadorRequest("12345678000199", null, null, null, null, 3, 1, 0),
            new TomadorRequest(null, "1", "x", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, 0, null)); // indicadorTotalTributos com opSimpNac=3
        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("ME/EPP"));
    }

    @Test
    void tributacaoSemIndicadorNemPercentualFalha() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", "1", 1L, null, new BigDecimal("10.00"),
            new PrestadorRequest("12345678000199", null, null, null, null, 2, null, 0),
            new TomadorRequest(null, "1", "x", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, null, null));
        assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
    }

    @Test
    void enderecoParcialDoTomadorFalha() {
        EmitirNfseRequest req = new EmitirNfseRequest(
            null, "3550308", "1", 1L, null, new BigDecimal("10.00"),
            null,
            // so bairro preenchido -> exige os demais campos de endereco
            new TomadorRequest(null, "1", "x", null, null, null, null, null, "Centro", null, null),
            new ServicoRequest(null, "010101", null, "x", null),
            new TributacaoRequest(1, 1, 0, null));
        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("tomador."));
    }

    @Test
    void mapeiaSubstituicaoParaDps() {
        EmitirNfseRequest req = valida().withSubstituicao(
            new SubstituicaoRequest(CHAVE_SUBSTITUIDA, "01", "Desenquadramento do Simples Nacional"));

        Dps dps = req.toDps("99999999000191");

        assertEquals(
            new Dps.Substituicao(CHAVE_SUBSTITUIDA, "01", "Desenquadramento do Simples Nacional"),
            dps.infDps().substituicao());
    }

    @Test
    void semSubstituicaoDpsFicaSemSubst() {
        assertNull(valida().toDps("99999999000191").infDps().substituicao());
    }

    @Test
    void substituicaoComCodigoForaDoDominioFalha() {
        EmitirNfseRequest req = valida().withSubstituicao(new SubstituicaoRequest(CHAVE_SUBSTITUIDA, "7", null));

        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("codigoMotivo"), ex.getMessage());
    }

    @Test
    void mapeiaIbsCbsParaDps() {
        Dps dps = comVersao("1.01").withIbsCbs(IBS_CBS).toDps("99999999000191");

        assertEquals(new Dps.IbsCbs(0, 1, "100301", 0, "000", "000001"), dps.infDps().ibsCbs());
    }

    @Test
    void semIbsCbsDpsFicaSemOGrupo() {
        assertNull(valida().toDps("99999999000191").infDps().ibsCbs());
    }

    @Test
    void ibsCbsComVersaoPadraoFalhaEmVezDeTrocarAVersao() {
        EmitirNfseRequest req = valida().withIbsCbs(IBS_CBS);

        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("exige versao 1.01 na DPS (recebido: 1.00)"), ex.getMessage());
    }

    @Test
    void ibsCbsESubstituicaoNaoSeSobrescrevem() {
        var substituicao = new SubstituicaoRequest(CHAVE_SUBSTITUIDA, "99", null);

        EmitirNfseRequest ibsCbsAntes = valida().withIbsCbs(IBS_CBS).withSubstituicao(substituicao);
        EmitirNfseRequest ibsCbsDepois = valida().withSubstituicao(substituicao).withIbsCbs(IBS_CBS);

        assertEquals(IBS_CBS, ibsCbsAntes.ibsCbs());
        assertEquals(ibsCbsAntes, ibsCbsDepois);
    }

    private static EmitirNfseRequest comVersao(String versaoDps) {
        EmitirNfseRequest base = valida();
        return new EmitirNfseRequest(versaoDps, base.codigoMunicipio(), base.serie(), base.numero(),
            base.dataCompetencia(), base.valorServico(), base.prestador(), base.tomador(), base.servico(),
            base.tributacao());
    }

    @Test
    void mapeiaInformacoesComplementaresParaDps() {
        String texto = "O MEI não está sujeito à retenção de ISS (Resolução CGSN 140/2018, art. 103, IV)";

        Dps dps = comInformacoesComplementares(texto).toDps("99999999000191");

        assertEquals(new Dps.InformacoesComplementares(texto), dps.infDps().servico().informacoesComplementares());
    }

    @Test
    void semInformacoesComplementaresDpsFicaSemInfoCompl() {
        assertNull(valida().toDps("99999999000191").infDps().servico().informacoesComplementares());
    }

    @Test
    void informacoesComplementaresForaDoDominioFalha() {
        EmitirNfseRequest req = comInformacoesComplementares("x".repeat(2001));

        var ex = assertThrows(IllegalArgumentException.class, () -> req.toDps("99999999000191"));
        assertTrue(ex.getMessage().contains("2000"), ex.getMessage());
    }

    private static EmitirNfseRequest comInformacoesComplementares(String texto) {
        return new EmitirNfseRequest(
            null, "3550308", "00900", 5L, null, new BigDecimal("100.00"),
            new PrestadorRequest("12345678000199", null, null, null, null, 2, null, 0),
            new TomadorRequest(null, "11144477735", "Fulano", null, null, null, null, null, null, null, null),
            new ServicoRequest(null, "010101", null, "Servico de teste", null, texto),
            new TributacaoRequest(1, 1, 0, null));
    }

    // Codigos so para exercitar o formato do XSD; nao sao orientacao fiscal.
    private static final IbsCbsRequest IBS_CBS = new IbsCbsRequest(0, 1, "100301", 0, "000", "000001");
    private static final String CHAVE_SUBSTITUIDA = "35503082123456780001990000000000000050261234567890";
}
