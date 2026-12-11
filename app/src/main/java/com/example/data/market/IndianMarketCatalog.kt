package com.example.data.market

import com.example.domain.model.Exchange
import com.example.domain.model.Instrument
import com.example.domain.model.MarketCapCategory
import com.example.domain.model.MarketSegment
import com.example.domain.model.SegmentAvailabilityStatus

object IndianMarketCatalog {

    val optionIndices: List<String> = listOf(
        "NIFTY50",
        "BANKNIFTY",
        "FINNIFTY",
        "MIDCPNIFTY",
        "SENSEX"
    )

    val instruments: List<Instrument> = listOf(
        // Major Indian Indices & Index Options Underlyings
        Instrument("NIFTY50", "NIFTY 50 Index", Exchange.NSE, MarketSegment.INDEX_OPTIONS, "Indices", MarketCapCategory.INDEX, "^NSEI", isIndex = true, isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("BANKNIFTY", "NIFTY Bank Index", Exchange.NSE, MarketSegment.INDEX_OPTIONS, "Banking Index", MarketCapCategory.INDEX, "^NSEBANK", isIndex = true, isFnoEligible = true, indexGroup = "BANK NIFTY"),
        Instrument("FINNIFTY", "NIFTY Financial Services", Exchange.NSE, MarketSegment.INDEX_OPTIONS, "Financials Index", MarketCapCategory.INDEX, "NIFTY_FIN_SERVICE.NS", isIndex = true, isFnoEligible = true, indexGroup = "FINNIFTY"),
        Instrument("MIDCPNIFTY", "NIFTY Midcap Select", Exchange.NSE, MarketSegment.INDEX_OPTIONS, "Midcap Index", MarketCapCategory.MID_CAP, "NIFTY_MID_SELECT.NS", isIndex = true, isFnoEligible = true, indexGroup = "MIDCPNIFTY"),
        Instrument("SENSEX", "BSE SENSEX 30", Exchange.BSE, MarketSegment.INDEX_OPTIONS, "Indices", MarketCapCategory.INDEX, "^BSESN", isIndex = true, isFnoEligible = true, indexGroup = "SENSEX"),
        Instrument("NIFTYMIDCAP100", "NIFTY Midcap 100", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "Midcap Index", MarketCapCategory.MID_CAP, "^CRSMID", isIndex = true, isFnoEligible = false, indexGroup = "NIFTY 200"),
        Instrument("NIFTYSMLCAP100", "NIFTY Smallcap 100", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "Smallcap Index", MarketCapCategory.SMALL_CAP, "NIFTY_SMLCAP_100.NS", isIndex = true, isFnoEligible = false, indexGroup = "NIFTY 500"),

        // NIFTY 50 & BANK NIFTY Constituents
        Instrument("RELIANCE", "Reliance Industries Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Energy", MarketCapCategory.LARGE_CAP, "RELIANCE.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("TCS", "Tata Consultancy Services", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "IT Services", MarketCapCategory.LARGE_CAP, "TCS.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("HDFCBANK", "HDFC Bank Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Banking", MarketCapCategory.LARGE_CAP, "HDFCBANK.NS", isFnoEligible = true, indexGroup = "BANK NIFTY"),
        Instrument("INFY", "Infosys Ltd", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "IT Services", MarketCapCategory.LARGE_CAP, "INFY.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("ICICIBANK", "ICICI Bank Ltd", Exchange.NSE, MarketSegment.STOCK_FUTURES, "Banking", MarketCapCategory.LARGE_CAP, "ICICIBANK.NS", isFnoEligible = true, indexGroup = "BANK NIFTY"),
        Instrument("SBIN", "State Bank of India", Exchange.NSE, MarketSegment.STOCK_OPTIONS, "Banking", MarketCapCategory.LARGE_CAP, "SBIN.NS", isFnoEligible = true, indexGroup = "BANK NIFTY"),
        Instrument("BHARTIARTL", "Bharti Airtel Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Telecom", MarketCapCategory.LARGE_CAP, "BHARTIARTL.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("ITC", "ITC Ltd", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "FMCG", MarketCapCategory.LARGE_CAP, "ITC.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("LT", "Larsen & Toubro Ltd", Exchange.NSE, MarketSegment.STOCK_FUTURES, "Infrastructure", MarketCapCategory.LARGE_CAP, "LT.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("TATAMOTORS", "Tata Motors Ltd", Exchange.BSE, MarketSegment.EQUITY_INTRADAY, "Automobiles", MarketCapCategory.LARGE_CAP, "TATAMOTORS.BO", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("AXISBANK", "Axis Bank Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Banking", MarketCapCategory.LARGE_CAP, "AXISBANK.NS", isFnoEligible = true, indexGroup = "BANK NIFTY"),
        Instrument("KOTAKBANK", "Kotak Mahindra Bank Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Banking", MarketCapCategory.LARGE_CAP, "KOTAKBANK.NS", isFnoEligible = true, indexGroup = "BANK NIFTY"),
        Instrument("SUNPHARMA", "Sun Pharmaceutical Ind.", Exchange.BSE, MarketSegment.EQUITY_DELIVERY, "Pharma", MarketCapCategory.LARGE_CAP, "SUNPHARMA.BO", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("BAJFINANCE", "Bajaj Finance Ltd", Exchange.NSE, MarketSegment.STOCK_OPTIONS, "Financials", MarketCapCategory.LARGE_CAP, "BAJFINANCE.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),
        Instrument("MARUTI", "Maruti Suzuki India Ltd", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "Automobiles", MarketCapCategory.LARGE_CAP, "MARUTI.NS", isFnoEligible = true, indexGroup = "NIFTY 50"),

        // NIFTY NEXT 50 / NIFTY 100 / 200 / 500
        Instrument("HAL", "Hindustan Aeronautics Ltd", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "Defence", MarketCapCategory.LARGE_CAP, "HAL.NS", isFnoEligible = true, indexGroup = "NIFTY NEXT 50"),
        Instrument("BEL", "Bharat Electronics Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Defence", MarketCapCategory.LARGE_CAP, "BEL.NS", isFnoEligible = true, indexGroup = "NIFTY NEXT 50"),
        Instrument("TRENT", "Trent Ltd", Exchange.NSE, MarketSegment.EQUITY_INTRADAY, "Retail", MarketCapCategory.LARGE_CAP, "TRENT.NS", isFnoEligible = true, indexGroup = "NIFTY NEXT 50"),
        Instrument("KPITTECH", "KPIT Technologies Ltd", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "IT Midcap", MarketCapCategory.MID_CAP, "KPITTECH.NS", isFnoEligible = false, indexGroup = "NIFTY 200"),
        Instrument("COFORGE", "Coforge Ltd", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "IT Midcap", MarketCapCategory.MID_CAP, "COFORGE.NS", isFnoEligible = true, indexGroup = "NIFTY 200"),
        Instrument("CDSL", "Central Depository Services", Exchange.NSE, MarketSegment.EQUITY_DELIVERY, "Financials", MarketCapCategory.SMALL_CAP, "CDSL.NS", isFnoEligible = false, indexGroup = "NIFTY 500"),

        // Currency & Commodity Derivatives (NSE / BSE)
        Instrument("USDINR", "USD/INR Currency Pair", Exchange.NSE, MarketSegment.CURRENCY_DERIVATIVES, "Currency", MarketCapCategory.DERIVATIVE, "INR=X", isFnoEligible = true, indexGroup = "CURRENCY"),
        Instrument("GOLD", "Gold Commodity Reference", Exchange.BSE, MarketSegment.COMMODITY_DERIVATIVES, "Commodities", MarketCapCategory.DERIVATIVE, "GC=F", isFnoEligible = true, indexGroup = "COMMODITY")
    )

    val defaultBenchmarks: List<String> = listOf("NIFTY50", "BANKNIFTY", "SENSEX", "FINNIFTY", "MIDCPNIFTY")

    fun findBySymbol(symbol: String): Instrument? =
        instruments.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }

    fun getSegmentAvailability(segment: MarketSegment, providerMode: String): SegmentAvailabilityStatus {
        if (providerMode == "LICENSED_PROXY") return SegmentAvailabilityStatus.LIVE_LICENSED
        return when (segment) {
            MarketSegment.EQUITY_DELIVERY,
            MarketSegment.EQUITY_INTRADAY -> SegmentAvailabilityStatus.DELAYED_PUBLIC
            else -> SegmentAvailabilityStatus.PENDING_LICENSED_FEED
        }
    }

    fun strikeStepFor(indexSymbol: String): Int = when (indexSymbol.uppercase()) {
        "BANKNIFTY" -> 100
        "SENSEX" -> 100
        "MIDCPNIFTY" -> 25
        else -> 50 // NIFTY50 & FINNIFTY
    }
}
