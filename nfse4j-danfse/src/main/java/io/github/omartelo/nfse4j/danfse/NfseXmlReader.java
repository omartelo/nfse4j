package io.github.omartelo.nfse4j.danfse;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Le o XML autorizado da NFS-e ({@code <NFSe><infNFSe>...<DPS><infDPS>}) e monta o {@link Danfse}
 * com os campos do modelo oficial da NT 008/2026 v1.03.01 (DANFSe Padrao). Le o leiaute 1.01 em
 * producao e, quando presentes, as tags do leiaute da NT 009 (vAjusteBC, vCalcAjusteBCISSQN,
 * vCalcAjusteBCIBSCBS, regApIBSCBSSN, cAtvSN, gTribSN, vReceitaBrutaSN). Combina o nivel administrativo (infNFSe: numeros,
 * municipios por nome, valores apurados, IBS/CBS totais) com a DPS embutida (prestador, tomador,
 * intermediario, servico, tributacao declarada). DOM do JDK (sem libs).
 *
 * <p>A navegacao usa filhos diretos ({@code child}/{@code descend}) nos pontos onde o mesmo nome
 * existe em niveis diferentes (ex.: {@code valores} e {@code IBSCBS} existem em infNFSe e em
 * infDPS) e busca em profundidade apenas dentro de escopos pequenos e sem ambiguidade.
 */
public final class NfseXmlReader {

    private NfseXmlReader() {
    }

    public static Danfse read(String xml) {
        Objects.requireNonNull(xml, "xml is required");
        try {
            Document doc = parse(xml);
            Element infNfse = firstByLocalName(doc.getDocumentElement(), "infNFSe");
            if (infNfse == null) {
                throw new DanfseException("XML nao contem elemento infNFSe (esperado o XML autorizado da NFS-e).");
            }
            Element dpsWrap = child(infNfse, "DPS");
            Element dps = dpsWrap != null ? child(dpsWrap, "infDPS") : firstByLocalName(infNfse, "infDPS");
            Element emit = child(infNfse, "emit");
            Element valoresNfse = child(infNfse, "valores");
            Element ibsCbsNfse = child(infNfse, "IBSCBS");
            Element prest = child(dps, "prest");
            Element toma = child(dps, "toma");
            Element interm = child(dps, "interm");
            Element serv = child(dps, "serv");
            Element valoresDps = child(dps, "valores");
            Element trib = child(valoresDps, "trib");
            Element tribMun = child(trib, "tribMun");
            Element tribFed = child(trib, "tribFed");
            Element totTrib = child(trib, "totTrib");
            Element ibsCbsDps = child(dps, "IBSCBS");
            // O leiaute 1.02 moveu dest de infDPS/IBSCBS para infDPS.
            Element dest = primeiroNaoNulo(child(ibsCbsDps, "dest"), child(dps, "dest"));
            Map<String, String> municipios = mapaMunicipios(infNfse, dps, serv, ibsCbsNfse);

            return new Danfse(
                chaveAcesso(infNfse),
                homologacao(dps),
                identificacao(infNfse, dps, ibsCbsDps),
                pessoa(emit, prest, municipios),
                pessoa(toma, null, municipios),
                pessoa(dest, null, municipios),
                pessoa(interm, null, municipios),
                servico(infNfse, serv),
                tributacaoMunicipal(infNfse, valoresNfse, dps, valoresDps, tribMun, prest),
                tributacaoFederal(tribFed),
                ibsCbs(ibsCbsNfse, ibsCbsDps, valoresNfse, valoresDps, tribFed),
                simplesNacional(ibsCbsNfse, prest),
                valores(valoresNfse, valoresDps, ibsCbsNfse, ibsCbsDps),
                totaisTributos(totTrib),
                informacoesComplementares(infNfse, dps, serv, valoresNfse, ibsCbsDps)
            );
        } catch (DanfseException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new DanfseException("Nao foi possivel ler o XML da NFS-e.", exception);
        }
    }

    // Coleta pares codigo->nome de municipio que o proprio XML fornece (cLocIncid/xLocIncid,
    // cLocEmi/xLocEmi, cLocPrestacao/xLocPrestacao). Resolve o nome no endereco do prestador/tomador
    // quando o municipio for um desses (caso comum: prestador na cidade de emissao). Sem tabela IBGE.
    private static Map<String, String> mapaMunicipios(Element infNfse, Element dps, Element serv, Element ibsCbsNfse) {
        Map<String, String> mapa = new HashMap<>();
        addPar(mapa, childText(infNfse, "cLocIncid"), childText(infNfse, "xLocIncid"));
        addPar(mapa, childText(dps, "cLocEmi"), childText(infNfse, "xLocEmi"));
        Element locPrest = child(serv, "locPrest");
        addPar(mapa, childText(locPrest, "cLocPrestacao"), childText(infNfse, "xLocPrestacao"));
        addPar(mapa, text(ibsCbsNfse, "cLocalidadeIncid"), text(ibsCbsNfse, "xLocalidadeIncid"));
        return mapa;
    }

    private static void addPar(Map<String, String> mapa, String codigo, String nome) {
        if (codigo != null && nome != null && !codigo.isBlank() && !nome.isBlank()) {
            mapa.putIfAbsent(codigo, nome);
        }
    }

    // Indicador de ambiente = tpAmb da DPS (1=producao, 2=homologacao), conforme o XSD.
    // ATENCAO: NAO usar ambGer (= "ambiente gerador da NFS-e", outro conceito): uma nota de
    // producao pode ter ambGer=2 e tpAmb=1, e usar ambGer marcaria producao como homologacao
    // (estampando "SEM VALIDADE JURIDICA" numa nota valida).
    private static boolean homologacao(Element dps) {
        return "2".equals(childText(dps, "tpAmb"));
    }

    private static String chaveAcesso(Element infNfse) {
        String id = infNfse.getAttribute("Id");
        if (id == null || id.isBlank()) {
            return null;
        }
        return id.startsWith("NFS") ? id.substring(3) : id;
    }

    private static Danfse.Identificacao identificacao(Element infNfse, Element dps, Element ibsCbsDps) {
        return new Danfse.Identificacao(
            childText(infNfse, "nNFSe"),
            dateOrNull(childText(dps, "dCompet")),
            offsetOrNull(childText(infNfse, "dhProc")),
            childText(dps, "nDPS"),
            childText(dps, "serie"),
            offsetOrNull(childText(dps, "dhEmi")),
            emitente(childText(dps, "tpEmit")),
            situacao(childText(infNfse, "cStat")),
            // A v1.03 aponta infDPS/finNFSe; no leiaute 1.01 a tag fica em infDPS/IBSCBS.
            finalidade(primeiroNaoVazio(childText(dps, "finNFSe"), childText(ibsCbsDps, "finNFSe"))),
            childText(infNfse, "xLocEmi"),
            ambienteGerador(childText(infNfse, "ambGer")),
            tipoAmbiente(childText(dps, "tpAmb")),
            childText(infNfse, "xLocPrestacao")
        );
    }

    /**
     * Prestador (emit do infNFSe + regTrib da DPS) ou tomador/destinatario/intermediario (escopo
     * proprio da DPS). No emit o endereco fica direto em enderNac; nos demais ha um <end> com
     * endNac/endExt aninhado.
     */
    private static Danfse.Pessoa pessoa(Element escopo, Element prestRegTrib, Map<String, String> municipios) {
        if (escopo == null) {
            return null;
        }
        Element regTrib = prestRegTrib == null ? null : child(prestRegTrib, "regTrib");
        Danfse.Endereco endereco;
        Element enderNac = child(escopo, "enderNac");
        if (enderNac != null) {
            endereco = endereco(enderNac, enderNac, municipios);
        } else {
            Element end = child(escopo, "end");
            Element nac = end == null ? null : primeiroNaoNulo(child(end, "endNac"), child(end, "endExt"));
            endereco = end == null ? null : endereco(end, nac != null ? nac : end, municipios);
        }
        return new Danfse.Pessoa(
            childText(escopo, "CNPJ"),
            childText(escopo, "CPF"),
            childText(escopo, "NIF"),
            childText(escopo, "IM"),
            childText(escopo, "xNome"),
            childText(escopo, "fone"),
            childText(escopo, "email"),
            endereco,
            simplesNacional(childText(regTrib, "opSimpNac")),
            regimeApuracao(childText(regTrib, "regApTribSN")),
            regimeApuracaoIbsCbs(childText(regTrib, "regApIBSCBSSN"))
        );
    }

    private static Danfse.Endereco endereco(Element escopo, Element nac, Map<String, String> municipios) {
        String cMun = childText(nac, "cMun");
        String nomeMun = cMun != null ? municipios.getOrDefault(cMun, cMun) : null;
        return new Danfse.Endereco(
            childText(escopo, "xLgr"),
            childText(escopo, "nro"),
            childText(escopo, "xCpl"),
            childText(escopo, "xBairro"),
            cMun,
            nomeMun,
            primeiroNaoVazio(childText(escopo, "UF"), childText(nac, "UF")),
            primeiroNaoVazio(childText(nac, "CEP"), childText(nac, "cEndPost"))
        );
    }

    private static Danfse.Servico servico(Element infNfse, Element serv) {
        Element cServ = child(serv, "cServ");
        Element locPrest = child(serv, "locPrest");
        return new Danfse.Servico(
            childText(cServ, "cTribNac"),
            childText(infNfse, "xTribNac"),
            childText(cServ, "cTribMun"),
            childText(infNfse, "xTribMun"),
            childText(cServ, "cNBS"),
            childText(infNfse, "xNBS"),
            childText(locPrest, "cLocPrestacao"),
            childText(infNfse, "xLocPrestacao"),
            childText(locPrest, "cPaisPrestacao"),
            childText(cServ, "xDescServ"),
            atividadeSimplesNacional(childText(cServ, "cAtvSN"))
        );
    }

    private static Danfse.TributacaoMunicipal tributacaoMunicipal(Element infNfse, Element valoresNfse,
            Element dps, Element valoresDps, Element tribMun, Element prest) {
        if (tribMun == null && valoresNfse == null) {
            return null;
        }
        Element exigSusp = child(tribMun, "exigSusp");
        Element bm = child(tribMun, "BM");
        Element regTrib = child(prest, "regTrib");
        return new Danfse.TributacaoMunicipal(
            tributacaoIssqn(childText(tribMun, "tribISSQN")),
            childText(infNfse, "cLocIncid"),
            childText(infNfse, "xLocIncid"),
            childText(tribMun, "cPaisResult"),
            regimeEspecial(childText(regTrib, "regEspTrib")),
            tipoImunidade(childText(tribMun, "tpImunidade")),
            suspensao(childText(exigSusp, "tpSusp")),
            childText(exigSusp, "nProcesso"),
            beneficioMunicipal(childText(valoresNfse, "tpBM")),
            // Item 2.4.5: vCalcBM da NFS-e, ou vCalcBM/vRedBCBM do grupo BM da DPS.
            decimalOrNull(primeiroNaoVazio(childText(valoresNfse, "vCalcBM"),
                primeiroNaoVazio(childText(bm, "vCalcBM"), childText(bm, "vRedBCBM")))),
            totalAjustesIssqn(valoresNfse, valoresDps, ibsCbsDeNfse(infNfse)),
            decimalOrNull(text(child(valoresDps, "vDescCondIncond"), "vDescIncond")),
            decimalOrNull(childText(valoresNfse, "vBC")),
            decimalOrNull(childText(valoresNfse, "pAliqAplic")),
            retencaoIssqn(childText(tribMun, "tpRetISSQN")),
            decimalOrNull(childText(valoresNfse, "vISSQN"))
        );
    }

    /**
     * "Total de Ajustes (Deducoes/Reducoes)" (item 2.4.5, formula corrigida na v1.03.01):
     * {@code infDPS/valores/vAjusteBC/vAjusteBCISSQN} + {@code infNFSe/valores/vCalcAjusteBCISSQN}.
     * E a mesma parcela de ajuste da formula da BC do ISSQN na NT 009 (vBC = vServ - descIncond -
     * (vAjusteBCISSQN + vCalcAjusteBCISSQN) - BM). A v1.03 somava tambem o vCalcAjusteBCIBSCBS, que
     * e ajuste do IBS/CBS. Sem nenhuma tag nova (leiaute 1.01 em producao), vale a regra da v1.02:
     * vDR ou vCalcDR + vCalcReeRepRes.
     */
    private static BigDecimal totalAjustesIssqn(Element valoresNfse, Element valoresDps, Element ibsCbsNfse) {
        BigDecimal ajusteDps = decimalOrNull(childText(child(valoresDps, "vAjusteBC"), "vAjusteBCISSQN"));
        BigDecimal ajusteCalculado = decimalOrNull(childText(valoresNfse, "vCalcAjusteBCISSQN"));
        if (ajusteDps != null || ajusteCalculado != null) {
            return somaOuNull(ajusteDps, ajusteCalculado);
        }
        Element vDedRed = child(valoresDps, "vDedRed");
        return somaOuNull(
            primeiroDecimal(childText(vDedRed, "vDR"), childText(valoresNfse, "vCalcDR")),
            vCalcReeRepRes(valoresNfse, ibsCbsNfse));
    }

    private static Element ibsCbsDeNfse(Element infNfse) {
        return child(infNfse, "IBSCBS");
    }

    /**
     * vCalcReeRepRes (leiaute 1.01): o XSD o coloca em infNFSe/IBSCBS/valores (TCRTCValoresIBSCBS);
     * infNFSe/valores fica como alternativa para XMLs que o tragam ali.
     */
    private static BigDecimal vCalcReeRepRes(Element valoresNfse, Element ibsCbsNfse) {
        return decimalOrNull(primeiroNaoVazio(childText(child(ibsCbsNfse, "valores"), "vCalcReeRepRes"),
            childText(valoresNfse, "vCalcReeRepRes")));
    }

    private static Danfse.TributacaoFederal tributacaoFederal(Element tribFed) {
        if (tribFed == null) {
            return null;
        }
        Element piscofins = child(tribFed, "piscofins");
        String tpRet = childText(piscofins, "tpRetPisCofins");
        return new Danfse.TributacaoFederal(
            decimalOrNull(childText(tribFed, "vRetIRRF")),
            decimalOrNull(childText(tribFed, "vRetCP")),
            decimalOrNull(childText(tribFed, "vRetCSLL")),
            decimalOrNull(childText(piscofins, "vPis")),
            decimalOrNull(childText(piscofins, "vCofins")),
            tpRet,
            retencaoPisCofins(tpRet)
        );
    }

    /**
     * IBS/CBS (NT 009, best-effort ate o leiaute entrar em producao): o declarado fica na DPS
     * (CST, cClassTrib, cIndOp) e o apurado no infNFSe (totCIBS, aliquotas, vTotNF). "Ajustes da
     * Base de Calculo" e o somatorio do item 2.4.5 da NT 008 v1.03: vDescIncond +
     * vCalcAjusteBCIBSCBS (vCalcReeRepRes no leiaute 1.01) + vISSQN + vPIS + vCOFINS +
     * vAjusteBCIBSCBSComExt. Como o ajuste de comercio exterior pode ser negativo, o total vai sem
     * sinal algebrico (valor absoluto).
     */
    private static Danfse.IbsCbs ibsCbs(Element ibsCbsNfse, Element ibsCbsDps,
            Element valoresNfse, Element valoresDps, Element tribFed) {
        if (ibsCbsNfse == null && ibsCbsDps == null) {
            return null;
        }
        // CST e cClassTrib ficam em trib no leiaute 1.02 e em trib/gIBSCBS no 1.01.
        Element tribDps = child(child(ibsCbsDps, "valores"), "trib");
        Element gIbsCbs = ibsCbsDps == null ? null : firstByLocalName(ibsCbsDps, "gIBSCBS");
        Element piscofins = child(tribFed, "piscofins");
        Element valoresIbsCbsNfse = child(ibsCbsNfse, "valores");
        BigDecimal ajusteCalculado = decimalOrNull(primeiroNaoVazio(
            childText(valoresIbsCbsNfse, "vCalcAjusteBCIBSCBS"), childText(valoresNfse, "vCalcAjusteBCIBSCBS")));
        BigDecimal exclusoes = somaOuNull(
            decimalOrNull(text(child(valoresDps, "vDescCondIncond"), "vDescIncond")),
            ajusteCalculado != null ? ajusteCalculado : vCalcReeRepRes(valoresNfse, ibsCbsNfse),
            decimalOrNull(childText(valoresNfse, "vISSQN")),
            decimalOrNull(childText(piscofins, "vPis")),
            decimalOrNull(childText(piscofins, "vCofins")),
            decimalOrNull(childText(child(valoresDps, "vAjusteBC"), "vAjusteBCIBSCBSComExt")));
        return new Danfse.IbsCbs(
            primeiroNaoVazio(childText(tribDps, "CST"), text(gIbsCbs, "CST")),
            primeiroNaoVazio(childText(tribDps, "cClassTrib"), text(gIbsCbs, "cClassTrib")),
            childText(ibsCbsDps, "cIndOp"),
            text(ibsCbsNfse, "cLocalidadeIncid"),
            text(ibsCbsNfse, "xLocalidadeIncid"),
            exclusoes == null ? null : exclusoes.abs(),
            decimalOrNull(text(valoresIbsCbsNfse, "vBC")),
            decimalOrNull(text(ibsCbsNfse, "pRedAliqUF")),
            decimalOrNull(text(ibsCbsNfse, "pRedAliqMun")),
            decimalOrNull(text(ibsCbsNfse, "pRedAliqCBS")),
            decimalOrNull(text(ibsCbsNfse, "pIBSUF")),
            decimalOrNull(text(ibsCbsNfse, "pIBSMun")),
            decimalOrNull(text(ibsCbsNfse, "pAliqEfetMun")),
            decimalOrNull(text(ibsCbsNfse, "vIBSMun")),
            decimalOrNull(text(ibsCbsNfse, "pAliqEfetUF")),
            decimalOrNull(text(ibsCbsNfse, "vIBSUF")),
            decimalOrNull(text(ibsCbsNfse, "vIBSTot")),
            decimalOrNull(text(ibsCbsNfse, "pCBS")),
            decimalOrNull(text(ibsCbsNfse, "pAliqEfetCBS")),
            decimalOrNull(text(ibsCbsNfse, "vCBS")),
            decimalOrNull(text(ibsCbsNfse, "vTotNF"))
        );
    }

    /**
     * Bloco Simples Nacional (2.1.11 da v1.03). Nota 5: pode ser suprimido quando o prestador nao e
     * optante; aqui some quando opSimpNac = 1 (ou ausente) e o XML nao traz nenhum dos campos. Para
     * optante (2 = MEI, 3 = ME/EPP, 4 = pendente) o bloco sai mesmo sem os campos, com "-" (Nota 13).
     */
    private static Danfse.SimplesNacional simplesNacional(Element ibsCbsNfse, Element prest) {
        Element gTribSN = ibsCbsNfse == null ? null : firstByLocalName(child(ibsCbsNfse, "totCIBS"), "gTribSN");
        Danfse.SimplesNacional sn = new Danfse.SimplesNacional(
            decimalOrNull(childText(child(ibsCbsNfse, "valores"), "vReceitaBrutaSN")),
            decimalOrNull(childText(gTribSN, "pIBSSN")),
            decimalOrNull(childText(gTribSN, "vIBSSN")),
            decimalOrNull(childText(gTribSN, "pCBSSN")),
            decimalOrNull(childText(gTribSN, "vCBSSN")));
        boolean temDados = sn.receitaBruta() != null || sn.aliquotaIbs() != null || sn.valorIbs() != null
            || sn.aliquotaCbs() != null || sn.valorCbs() != null;
        String opcao = childText(child(prest, "regTrib"), "opSimpNac");
        boolean optante = "2".equals(opcao) || "3".equals(opcao) || "4".equals(opcao);
        return optante || temDados ? sn : null;
    }

    private static Danfse.Valores valores(Element valoresNfse, Element valoresDps, Element ibsCbsNfse,
            Element ibsCbsDps) {
        Element vServPrest = child(valoresDps, "vServPrest");
        Element vDescCondIncond = child(valoresDps, "vDescCondIncond");
        BigDecimal vLiq = decimalOrNull(childText(valoresNfse, "vLiq"));
        BigDecimal vTotNF = decimalOrNull(text(ibsCbsNfse, "vTotNF"));
        return new Danfse.Valores(
            decimalOrNull(childText(vServPrest, "vServ")),
            decimalOrNull(childText(vDescCondIncond, "vDescIncond")),
            decimalOrNull(childText(vDescCondIncond, "vDescCond")),
            decimalOrNull(childText(valoresNfse, "vTotalRet")),
            vLiq,
            // Item 2.4.5 (v1.03): vTotNF; sem o grupo IBSCBS na DPS, o campo reflete o vLiq.
            vTotNF != null ? vTotNF : (ibsCbsDps == null ? vLiq : null)
        );
    }

    private static Danfse.TotaisTributos totaisTributos(Element totTrib) {
        if (totTrib == null) {
            return null;
        }
        Element vTotTrib = child(totTrib, "vTotTrib");
        Element pTotTrib = child(totTrib, "pTotTrib");
        return new Danfse.TotaisTributos(
            decimalOrNull(childText(vTotTrib, "vTotTribFed")),
            decimalOrNull(childText(vTotTrib, "vTotTribEst")),
            decimalOrNull(childText(vTotTrib, "vTotTribMun")),
            decimalOrNull(childText(pTotTrib, "pTotTribFed")),
            decimalOrNull(childText(pTotTrib, "pTotTribEst")),
            decimalOrNull(childText(pTotTrib, "pTotTribMun")),
            decimalOrNull(childText(totTrib, "pTotTribSN")),
            "0".equals(childText(totTrib, "indTotTrib"))
        );
    }

    /**
     * Uniao das informacoes complementares na ordem do item 2.4.5 da NT 008 v1.03 (Inf. Cont.;
     * NFS-e Subst.; Doc. Ref.; Inf. Obra; Inf. Imovel; Insc. Imob.; Cod. Evt.; Doc. Tec.; Num. Ped.;
     * Item Ped.; Inf. A. T. Mun.), separadas por pipes. Notas 9 e 10: os campos dos grupos obra e
     * imovel vao como "Inf. Obra - <campo>: <valor>" e "Inf. Imovel - <campo>: <valor>"; a inscricao
     * imobiliaria fica no formato proprio "Insc. Imob.: ". A linha obrigatoria dos Totais
     * Aproximados dos Tributos e montada na renderizacao a partir de {@link Danfse#totaisTributos()}.
     */
    private static String informacoesComplementares(Element infNfse, Element dps, Element serv,
            Element valoresNfse, Element ibsCbsDps) {
        Element infoCompl = firstByLocalName(serv, "infoCompl");
        Element subst = child(dps, "subst");
        Element obra = firstByLocalName(serv, "obra");
        // O bloco imovel fica em infDPS/IBSCBS/imovel, irmao de serv: a busca com escopo em serv
        // alcanca apenas a inscricao do bloco obra (serv/obra).
        Element imovel = child(ibsCbsDps, "imovel");
        List<String> partes = new ArrayList<>();
        add(partes, "Inf. Cont.: ",
            primeiroNaoVazio(childText(infoCompl, "xInfComp"), childText(dps, "xInfComp")));
        add(partes, "NFS-e Subst.: ", childText(subst, "chSubstda"));
        add(partes, "Doc. Ref.: ", text(infoCompl, "docRef"));
        add(partes, "Inf. Obra - Cód. Obra: ", primeiroNaoVazio(childText(obra, "cObra"), text(serv, "cObra")));
        add(partes, "Inf. Obra - CIB: ", text(obra, "cCIB"));
        add(partes, "Inf. Obra - CEP: ", text(obra, "CEP"));
        add(partes, "Inf. Obra - CEP Ext.: ", text(obra, "cEndPost"));
        add(partes, "Inf. Imóvel - CIB: ", juntarVirgula(textosDistintos(imovel, "cCIB")));
        add(partes, "Inf. Imóvel - CEP: ", juntarVirgula(textosDistintos(imovel, "CEP")));
        add(partes, "Insc. Imob.: ",
            primeiroNaoVazio(text(serv, "inscImobFisc"), childText(imovel, "inscImobFisc")));
        add(partes, "Cod. Evt.: ", text(serv, "idAtvEvt"));
        add(partes, "Doc. Tec.: ", text(infoCompl, "idDocTec"));
        add(partes, "Núm. Ped.: ", childText(infoCompl, "xPed"));
        add(partes, "Item Ped.: ", juntarVirgula(childTexts(child(infoCompl, "gItemPed"), "xItemPed")));
        add(partes, "Inf. A. T. Mun.: ", childText(valoresNfse, "xOutInf"));
        encurtarInfCont(partes);
        return partes.isEmpty() ? null : String.join(" | ", partes);
    }

    /** Limite do campo de informacoes complementares antes das reticencias (item 2.4.5: 2000 - 3). */
    static final int LIMITE_INFORMACOES_COMPLEMENTARES = 1997;

    private static final String INF_CONT = "Inf. Cont.: ";

    /**
     * Item 2.4.5 (v1.03): os campos das informacoes complementares saem por completo, menos o
     * xInfComp, que e abreviado para dar prioridade aos demais. Se a uniao passar do limite, so o
     * segmento "Inf. Cont.:" encolhe (com reticencias); o corte geral fica como ultima protecao.
     */
    private static void encurtarInfCont(List<String> partes) {
        if (partes.isEmpty() || !partes.get(0).startsWith(INF_CONT)) {
            return;
        }
        int total = String.join(" | ", partes).length();
        int excesso = total - LIMITE_INFORMACOES_COMPLEMENTARES;
        if (excesso <= 0) {
            return;
        }
        String texto = partes.get(0).substring(INF_CONT.length());
        int cabe = texto.length() - excesso - 3;
        if (cabe <= 0) {
            partes.remove(0);
            return;
        }
        int corte = texto.lastIndexOf(' ', cabe);
        if (corte < cabe / 2) {
            corte = cabe;
        }
        partes.set(0, INF_CONT + texto.substring(0, corte).trim() + "...");
    }

    /** Textos distintos de todos os descendentes com o local name (o imovel da NT 009 repete grupos). */
    private static List<String> textosDistintos(Element scope, String localName) {
        List<String> valores = new ArrayList<>();
        coletar(scope, localName, valores);
        return valores;
    }

    private static void coletar(Element scope, String localName, List<String> valores) {
        if (scope == null) {
            return;
        }
        NodeList children = scope.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element element) {
                if (localName.equals(localName(element))) {
                    String texto = textOf(element);
                    if (texto != null && !valores.contains(texto)) {
                        valores.add(texto);
                    }
                } else {
                    coletar(element, localName, valores);
                }
            }
        }
    }

    private static void add(List<String> partes, String prefixo, String valor) {
        if (valor != null && !valor.isBlank()) {
            partes.add(prefixo == null ? valor.trim() : prefixo + valor.trim());
        }
    }

    // ---- mapeamentos de codigos para rotulos (fallback: o proprio codigo) ----

    private static String emitente(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Prestador";
            case "2" -> "Tomador";
            case "3" -> "Intermediário";
            default -> codigo;
        };
    }

    /** Situacao da NFS-e (TStat do leiaute 1.01). */
    private static String situacao(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "100" -> "NFS-e Gerada";
            case "102" -> "NFS-e de Decisão Judicial";
            case "103" -> "NFS-e Avulsa";
            case "107" -> "NFS-e MEI";
            default -> codigo;
        };
    }

    /** Finalidade da emissao (TSRTCFinNFSe do leiaute 1.01). */
    private static String finalidade(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "0" -> "NFS-e regular";
            default -> codigo;
        };
    }

    /**
     * Tipo de Beneficio Municipal (TBMISSQN do leiaute 1.01). As opcoes 2 a 4 sao descritas no
     * leiaute referenciando as tags do proprio grupo (ppBM, vInfoBM, aliqDifBM); aqui viram texto
     * legivel, ja que o DANFSe exibe a descricao e nao o leiaute.
     */
    private static String beneficioMunicipal(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Isenção";
            case "2" -> "Redução da Base de Cálculo (%)";
            case "3" -> "Redução da Base de Cálculo (R$)";
            case "4" -> "Alíquota Diferenciada";
            default -> codigo;
        };
    }

    private static String ambienteGerador(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Prefeitura";
            case "2" -> "Ambiente Nacional";
            default -> codigo;
        };
    }

    private static String tipoAmbiente(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Produção";
            case "2" -> "Produção Restrita";
            default -> codigo;
        };
    }

    private static String simplesNacional(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Não Optante";
            case "2" -> "Optante - Microempreendedor Individual (MEI)";
            case "3" -> "Optante - Microempresa ou Empresa de Pequeno Porte (ME/EPP)";
            // Opcao nova da NT 009 (opcao pelo SN pendente de regularizacao ou julgamento).
            case "4" -> "Optante - Opção Pendente";
            default -> codigo;
        };
    }

    private static String regimeApuracao(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Regime de apuração dos tributos federais e municipal pelo SN";
            case "2" -> "Regime de apuração dos tributos federais pelo SN e ISSQN por fora do SN";
            case "3" -> "Tributos federais e ISSQN por fora do SN";
            default -> codigo;
        };
    }

    /** Regime de apuracao do IBS/CBS pelo SN (regApIBSCBSSN, NT 009). */
    private static String regimeApuracaoIbsCbs(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "IBS e CBS apurados pelo SN";
            case "2" -> "CBS apurada pelo SN e IBS pelo regime regular";
            case "3" -> "IBS e CBS apurados pelo regime regular";
            default -> codigo;
        };
    }

    /**
     * Codigo da atividade do Simples Nacional (cAtvSN, NT 009). A NT 008 v1.03 cita as opcoes 07 a
     * 14 e 99; a NT 009 v1.02 lista 90 para operacoes nao tributadas. As duas viram a mesma descricao.
     */
    private static String atividadeSimplesNacional(String codigo) {
        if (codigo == null) {
            return null;
        }
        String descricao = switch (codigo.replaceFirst("^0+(?=\\d)", "")) {
            case "7" -> "Serviços com ISS tributados exclusivamente pelo Anexo III";
            case "8" -> "Serviços contábeis com ISS fixo em guia municipal - Anexo III";
            case "9" -> "Serviços sujeitos ao Fator R - Anexo III ou V";
            case "10" -> "Transporte municipal de passageiros (subitem 16.01) - Anexo III";
            case "11" -> "Locação de bens móveis e operações com intangíveis e direitos sem ISS - Anexo III";
            case "12" -> "Construção civil (subitens 7.02 e 7.05) - Anexo III";
            case "13" -> "Construção civil (subitens 7.02 e 7.05) - Anexo IV";
            case "14" -> "Serviços - Anexo IV";
            case "90", "99" -> "Operações não tributadas";
            default -> null;
        };
        return descricao == null ? codigo : codigo + " - " + descricao;
    }

    private static String regimeEspecial(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "0" -> "Nenhum";
            case "1" -> "Ato Cooperado (Cooperativa)";
            case "2" -> "Estimativa";
            case "3" -> "Microempresa Municipal";
            case "4" -> "Notário ou Registrador";
            case "5" -> "Profissional Autônomo";
            case "6" -> "Sociedade de Profissionais";
            case "9" -> "Outros";
            default -> codigo;
        };
    }

    private static String tipoImunidade(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Patrimônio, renda ou serviços, uns dos outros";
            case "2" -> "Templos de qualquer culto";
            case "3" -> "Patrimônio, renda ou serviços dos partidos políticos, entidades sindicais e "
                + "instituições de educação e assistência social, sem fins lucrativos";
            case "4" -> "Livros, jornais, periódicos e o papel destinado a sua impressão";
            case "5" -> "Fonogramas e videofonogramas musicais produzidos no Brasil";
            default -> codigo;
        };
    }

    private static String suspensao(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Exigibilidade Suspensa por Decisão Judicial";
            case "2" -> "Exigibilidade Suspensa por Processo Administrativo";
            default -> codigo;
        };
    }

    private static String tributacaoIssqn(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Operação Tributável";
            case "2" -> "Imunidade";
            case "3" -> "Exportação de serviço";
            case "4" -> "Não Incidência";
            default -> codigo;
        };
    }

    private static String retencaoIssqn(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "1" -> "Não Retido";
            case "2" -> "Retido pelo Tomador";
            case "3" -> "Retido pelo Intermediário";
            default -> codigo;
        };
    }

    private static String retencaoPisCofins(String codigo) {
        if (codigo == null) {
            return null;
        }
        return switch (codigo) {
            case "0" -> "PIS/COFINS/CSLL Não Retidos";
            case "1" -> "PIS/COFINS Retidos";
            case "2" -> "PIS/COFINS Não Retidos";
            case "3" -> "PIS/COFINS/CSLL Retidos";
            case "4" -> "PIS/COFINS Retidos, CSLL Não Retido";
            case "5" -> "PIS Retido, COFINS/CSLL Não Retido";
            case "6" -> "COFINS Retido, PIS/CSLL Não Retido";
            case "7" -> "PIS Não Retido, COFINS/CSLL Retidos";
            case "8" -> "PIS/COFINS Não Retidos, CSLL Retido";
            case "9" -> "COFINS Não Retido, PIS/CSLL Retidos";
            default -> codigo;
        };
    }

    // ---- helpers DOM ----

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /** Filho DIRETO por local name (sem descer na arvore) — seguro para nomes repetidos em niveis. */
    private static Element child(Element scope, String localName) {
        if (scope == null) {
            return null;
        }
        NodeList children = scope.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element element && localName.equals(localName(element))) {
                return element;
            }
        }
        return null;
    }

    /** Texto de um filho DIRETO. */
    private static String childText(Element scope, String localName) {
        return textOf(child(scope, localName));
    }

    /** Texto de todos os filhos diretos com o localName informado (ex.: xItemPed, ate 99x). */
    private static List<String> childTexts(Element scope, String localName) {
        List<String> valores = new ArrayList<>();
        if (scope == null) {
            return valores;
        }
        NodeList children = scope.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element element && localName.equals(localName(element))) {
                String texto = textOf(element);
                if (texto != null && !texto.isBlank()) {
                    valores.add(texto.trim());
                }
            }
        }
        return valores;
    }

    private static String juntarVirgula(List<String> valores) {
        return valores.isEmpty() ? null : String.join(", ", valores);
    }

    /** Primeiro descendente por local name (depth-first). Usar apenas em escopos sem ambiguidade. */
    private static Element firstByLocalName(Element scope, String localName) {
        if (scope == null) {
            return null;
        }
        NodeList children = scope.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node instanceof Element element) {
                if (localName.equals(localName(element))) {
                    return element;
                }
                Element nested = firstByLocalName(element, localName);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    /** Texto do primeiro descendente. Usar apenas em escopos pequenos e sem ambiguidade. */
    private static String text(Element scope, String localName) {
        return textOf(firstByLocalName(scope, localName));
    }

    private static String textOf(Element element) {
        if (element == null) {
            return null;
        }
        String content = element.getTextContent();
        return content == null || content.isBlank() ? null : content.trim();
    }

    private static String localName(Element element) {
        return element.getLocalName() != null ? element.getLocalName() : element.getTagName();
    }

    private static Element primeiroNaoNulo(Element a, Element b) {
        return a != null ? a : b;
    }

    private static String primeiroNaoVazio(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    private static BigDecimal primeiroDecimal(String a, String b) {
        return a != null ? decimalOrNull(a) : decimalOrNull(b);
    }

    /** Soma ignorando nulls; retorna null se TODAS as parcelas forem null (campo ausente -> "-"). */
    private static BigDecimal somaOuNull(BigDecimal... parcelas) {
        BigDecimal soma = null;
        for (BigDecimal parcela : parcelas) {
            if (parcela != null) {
                soma = soma == null ? parcela : soma.add(parcela);
            }
        }
        return soma;
    }

    private static BigDecimal decimalOrNull(String value) {
        return value == null ? null : new BigDecimal(value.trim());
    }

    private static LocalDate dateOrNull(String value) {
        return value == null ? null : LocalDate.parse(value.trim());
    }

    private static OffsetDateTime offsetOrNull(String value) {
        return value == null ? null : OffsetDateTime.parse(value.trim());
    }
}
