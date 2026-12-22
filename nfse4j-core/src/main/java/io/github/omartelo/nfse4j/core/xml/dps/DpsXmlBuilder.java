package io.github.omartelo.nfse4j.core.xml.dps;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import java.io.StringWriter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

public final class DpsXmlBuilder {
    private static final String NAMESPACE = "http://www.sped.fazenda.gov.br/nfse";
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    // dhEmi sempre no fuso oficial (America/Sao_Paulo), independente do fuso do servidor.
    private static final ZoneId ZONA_BR = ZoneId.of("America/Sao_Paulo");

    /** Formata um instante no fuso oficial (America/Sao_Paulo), p/ dhEmi e dhEvento. */
    public static String formatarDataHora(OffsetDateTime dataHora) {
        return DATE_TIME_FORMATTER.format(dataHora.atZoneSameInstant(ZONA_BR));
    }

    public String build(Dps dps) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document document = factory.newDocumentBuilder().newDocument();

            Element root = document.createElementNS(NAMESPACE, "DPS");
            root.setAttribute("versao", dps.versao());
            document.appendChild(root);

            Element infDps = element(root, "infDPS");
            infDps.setAttribute("Id", dps.infDps().id());
            buildInfDps(infDps, dps.infDps());

            return toXml(document);
        } catch (Exception exception) {
            throw new DpsXmlException("Nao foi possivel gerar XML da DPS.", exception);
        }
    }

    private void buildInfDps(Element parent, Dps.InfDps data) {
        append(parent, "tpAmb", data.tipoAmbiente());
        append(parent, "dhEmi", formatarDataHora(data.dataHoraEmissao()));
        append(parent, "verAplic", data.versaoAplicativo());
        append(parent, "serie", data.serie());
        append(parent, "nDPS", data.numero());
        append(parent, "dCompet", data.dataCompetencia());
        append(parent, "tpEmit", data.tipoEmitente());
        append(parent, "cLocEmi", data.codigoLocalEmissao());
        buildSubstituicao(parent, data.substituicao());
        buildPrestador(parent, data.prestador());
        buildPessoa(parent, "toma", data.tomador());
        buildServico(parent, data.servico());
        buildValores(parent, data.valores());
        buildIbsCbs(parent, data.ibsCbs());
    }

    private void buildSubstituicao(Element parent, Dps.Substituicao data) {
        if (data == null) {
            return;
        }
        Element subst = element(parent, "subst");
        append(subst, "chSubstda", data.chaveSubstituida());
        append(subst, "cMotivo", data.codigoMotivo());
        append(subst, "xMotivo", data.descricaoMotivo());
    }

    private void buildPrestador(Element parent, Dps.Prestador data) {
        Element prestador = element(parent, "prest");
        append(prestador, "CNPJ", data.cnpj());
        append(prestador, "CPF", data.cpf());
        append(prestador, "NIF", data.nif());
        append(prestador, "cNaoNIF", data.codigoNaoNif());
        append(prestador, "CAEPF", data.caepf());
        append(prestador, "IM", data.inscricaoMunicipal());
        append(prestador, "xNome", data.nome());
        if (data.endereco() != null) {
            buildEndereco(prestador, data.endereco());
        }
        append(prestador, "fone", data.telefone());
        append(prestador, "email", data.email());

        if (data.regimeTributario() != null) {
            Element regime = element(prestador, "regTrib");
            append(regime, "opSimpNac", data.regimeTributario().opcaoSimplesNacional());
            append(regime, "regApTribSN", data.regimeTributario().regimeApuracaoSimplesNacional());
            append(regime, "regEspTrib", data.regimeTributario().regimeEspecialTributacao());
        }
    }

    /** TCInfoPessoa do XSD, usado pelo tomador e pelo fornecedor de documento de deducao. */
    private void buildPessoa(Element parent, String nomeDoGrupo, Dps.Tomador data) {
        Element pessoa = element(parent, nomeDoGrupo);
        append(pessoa, "CNPJ", data.cnpj());
        append(pessoa, "CPF", data.cpf());
        append(pessoa, "NIF", data.nif());
        append(pessoa, "cNaoNIF", data.codigoNaoNif());
        append(pessoa, "CAEPF", data.caepf());
        append(pessoa, "IM", data.inscricaoMunicipal());
        append(pessoa, "xNome", data.nome());
        if (data.endereco() != null) {
            buildEndereco(pessoa, data.endereco());
        }
        append(pessoa, "fone", data.telefone());
        append(pessoa, "email", data.email());
    }

    private void buildEndereco(Element parent, Dps.Endereco data) {
        Element endereco = element(parent, "end");
        if (hasText(data.codigoMunicipio()) || hasText(data.cep())) {
            Element nacional = element(endereco, "endNac");
            append(nacional, "cMun", data.codigoMunicipio());
            append(nacional, "CEP", data.cep());
        }
        if (data.exterior() != null) {
            Element exterior = element(endereco, "endExt");
            append(exterior, "cPais", data.exterior().codigoPais());
            append(exterior, "cEndPost", data.exterior().codigoEnderecamentoPostal());
            append(exterior, "xCidade", data.exterior().cidade());
            append(exterior, "xEstProvReg", data.exterior().estadoProvinciaRegiao());
        }
        append(endereco, "xLgr", data.logradouro());
        append(endereco, "nro", data.numero());
        append(endereco, "xCpl", data.complemento());
        append(endereco, "xBairro", data.bairro());
    }

    private void buildServico(Element parent, Dps.Servico data) {
        Element servico = element(parent, "serv");
        Element local = element(servico, "locPrest");
        append(local, "cLocPrestacao", data.codigoLocalPrestacao());
        Element codigoServico = element(servico, "cServ");
        append(codigoServico, "cTribNac", data.codigoTributacaoNacional());
        append(codigoServico, "cTribMun", data.codigoTributacaoMunicipal());
        append(codigoServico, "xDescServ", data.descricao());
        append(codigoServico, "cNBS", data.codigoNbs());
        if (data.informacoesComplementares() != null) {
            Element informacoesComplementares = element(servico, "infoCompl");
            append(informacoesComplementares, "xInfComp", data.informacoesComplementares().texto());
        }
    }

    private void buildValores(Element parent, Dps.Valores data) {
        Element valores = element(parent, "valores");
        Element servicoPrestado = element(valores, "vServPrest");
        append(servicoPrestado, "vReceb", money(data.valorRecebido()));
        append(servicoPrestado, "vServ", money(data.valorServico()));
        if (data.descontos() != null) {
            Element descontos = element(valores, "vDescCondIncond");
            append(descontos, "vDescIncond", money(data.descontos().incondicionado()));
            append(descontos, "vDescCond", money(data.descontos().condicionado()));
        }
        if (data.deducaoReducao() != null) {
            Element deducaoReducao = element(valores, "vDedRed");
            append(deducaoReducao, "pDR", percentage(data.deducaoReducao().percentual()));
            append(deducaoReducao, "vDR", money(data.deducaoReducao().valor()));
            buildDocumentosDeducao(deducaoReducao, data.deducaoReducao().documentos());
        }

        Element trib = element(valores, "trib");
        buildTributacaoMunicipal(trib, data.tributacao());
        buildTributacaoFederal(trib, data.tributacao().tributacaoFederal());
        buildTotalTributos(trib, data.tributacao());
    }

    private void buildDocumentosDeducao(Element deducaoReducao, List<Dps.DocumentoDeducao> data) {
        if (data == null) {
            return;
        }
        Element documentos = element(deducaoReducao, "documentos");
        for (Dps.DocumentoDeducao documento : data) {
            Element doc = element(documentos, "docDedRed");
            append(doc, "chNFSe", documento.chaveNfse());
            append(doc, "chNFe", documento.chaveNfe());
            if (documento.nfseMunicipal() != null) {
                Element nfseMun = element(doc, "NFSeMun");
                append(nfseMun, "cMunNFSeMun", documento.nfseMunicipal().codigoMunicipio());
                append(nfseMun, "nNFSeMun", documento.nfseMunicipal().numero());
                append(nfseMun, "cVerifNFSeMun", documento.nfseMunicipal().codigoVerificacao());
            }
            if (documento.notaFiscalServico() != null) {
                Element nfNfs = element(doc, "NFNFS");
                append(nfNfs, "nNFS", documento.notaFiscalServico().numero());
                append(nfNfs, "modNFS", documento.notaFiscalServico().modelo());
                append(nfNfs, "serieNFS", documento.notaFiscalServico().serie());
            }
            append(doc, "nDocFisc", documento.numeroDocumentoFiscal());
            append(doc, "nDoc", documento.numeroDocumento());
            append(doc, "tpDedRed", documento.tipo());
            append(doc, "xDescOutDed", documento.descricaoOutraDeducao());
            append(doc, "dtEmiDoc", documento.dataEmissao());
            append(doc, "vDedutivelRedutivel", money(documento.valorDedutivelRedutivel()));
            append(doc, "vDeducaoReducao", money(documento.valorDeducaoReducao()));
            if (documento.fornecedor() != null) {
                buildPessoa(doc, "fornec", documento.fornecedor());
            }
        }
    }

    private void buildTributacaoMunicipal(Element trib, Dps.Tributacao data) {
        Element tribMun = element(trib, "tribMun");
        append(tribMun, "tribISSQN", data.tributacaoIssqn());
        append(tribMun, "cPaisResult", data.codigoPaisResultado());
        append(tribMun, "tpImunidade", data.tipoImunidade());
        if (data.exigibilidadeSuspensa() != null) {
            Element exigSusp = element(tribMun, "exigSusp");
            append(exigSusp, "tpSusp", data.exigibilidadeSuspensa().tipo());
            append(exigSusp, "nProcesso", data.exigibilidadeSuspensa().numeroProcesso());
        }
        if (data.beneficioMunicipal() != null) {
            Element bm = element(tribMun, "BM");
            append(bm, "nBM", data.beneficioMunicipal().numero());
            append(bm, "vRedBCBM", money(data.beneficioMunicipal().valorReducaoBaseCalculo()));
            append(bm, "pRedBCBM", percentage(data.beneficioMunicipal().percentualReducaoBaseCalculo()));
        }
        append(tribMun, "tpRetISSQN", data.tipoRetencaoIssqn());
        append(tribMun, "pAliq", percentage(data.aliquotaIssqn()));
    }

    private void buildTributacaoFederal(Element trib, Dps.TributacaoFederal data) {
        if (data == null) {
            return;
        }
        Element tribFed = element(trib, "tribFed");
        Dps.PisCofins pisCofins = data.pisCofins();
        if (pisCofins != null) {
            Element piscofins = element(tribFed, "piscofins");
            append(piscofins, "CST", pisCofins.cst());
            append(piscofins, "vBCPisCofins", money(pisCofins.baseCalculo()));
            append(piscofins, "pAliqPis", percentage(pisCofins.aliquotaPis()));
            append(piscofins, "pAliqCofins", percentage(pisCofins.aliquotaCofins()));
            append(piscofins, "vPis", money(pisCofins.valorPis()));
            append(piscofins, "vCofins", money(pisCofins.valorCofins()));
            append(piscofins, "tpRetPisCofins", pisCofins.tipoRetencao());
        }
        append(tribFed, "vRetCP", money(data.valorRetidoCp()));
        append(tribFed, "vRetIRRF", money(data.valorRetidoIrrf()));
        append(tribFed, "vRetCSLL", money(data.valorRetidoCsll()));
    }

    private void buildTotalTributos(Element trib, Dps.Tributacao data) {
        boolean informaTotalTributos = Stream.of(
            data.valorTotalTributos(),
            data.percentualTotalTributos(),
            data.indicadorTotalTributos(),
            data.percentualTotalTributosSimplesNacional()
        ).anyMatch(Objects::nonNull);
        if (!informaTotalTributos) {
            return;
        }

        Element totalTributos = element(trib, "totTrib");
        if (data.valorTotalTributos() != null) {
            Element valor = element(totalTributos, "vTotTrib");
            append(valor, "vTotTribFed", money(data.valorTotalTributos().federal()));
            append(valor, "vTotTribEst", money(data.valorTotalTributos().estadual()));
            append(valor, "vTotTribMun", money(data.valorTotalTributos().municipal()));
        }
        if (data.percentualTotalTributos() != null) {
            Element percentual = element(totalTributos, "pTotTrib");
            append(percentual, "pTotTribFed", percentage(data.percentualTotalTributos().federal()));
            append(percentual, "pTotTribEst", percentage(data.percentualTotalTributos().estadual()));
            append(percentual, "pTotTribMun", percentage(data.percentualTotalTributos().municipal()));
        }
        append(totalTributos, "indTotTrib", data.indicadorTotalTributos());
        append(totalTributos, "pTotTribSN", percentage(data.percentualTotalTributosSimplesNacional()));
    }

    private void buildIbsCbs(Element parent, Dps.IbsCbs data) {
        if (data == null) {
            return;
        }
        Element ibsCbs = element(parent, "IBSCBS");
        append(ibsCbs, "finNFSe", data.finalidade());
        append(ibsCbs, "indFinal", data.consumoPessoal());
        append(ibsCbs, "cIndOp", data.codigoIndicadorOperacao());
        append(ibsCbs, "indDest", data.indicadorDestinatario());
        Element situacaoTributaria = element(element(element(ibsCbs, "valores"), "trib"), "gIBSCBS");
        append(situacaoTributaria, "CST", data.cst());
        append(situacaoTributaria, "cClassTrib", data.codigoClassificacaoTributaria());
    }

    private static Element element(Element parent, String name) {
        Document document = parent.getOwnerDocument();
        Element element = document.createElement(name);
        parent.appendChild(element);
        return element;
    }

    private static void append(Element parent, String name, Object value) {
        if (value == null || (value instanceof String text && text.isBlank())) {
            return;
        }

        Element element = element(parent, name);
        element.appendChild(parent.getOwnerDocument().createTextNode(value.toString()));
    }

    private static String money(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String percentage(BigDecimal value) {
        if (value == null) {
            return null;
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String toXml(Document document) throws Exception {
        TransformerFactory transformerFactory = TransformerFactory.newInstance();
        var transformer = transformerFactory.newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.INDENT, "no");

        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(writer));
        return writer.toString().replace("\n", "").replace("\r", "");
    }
}
