package JAVAPROJECT;
import java.io.*;
import java.util.*;

class Trade {
    String symbol;
    double quantity;
    double price;

    public Trade(String symbol, double quantity, double price) {
        this.symbol = symbol;
        this.quantity = quantity;
        this.price = price;
    }
}

abstract class Asset {
    String symbol;
    double quantity;

    public Asset(String symbol, double quantity) {
        this.symbol = symbol;
        this.quantity = quantity;
    }

    public abstract double getValuation(double marketPrice);
}

class Crypto extends Asset {
    double avgBuyPrice;

    public Crypto(String symbol, double quantity, double avgBuyPrice) {
        super(symbol, quantity);
        this.avgBuyPrice = avgBuyPrice;
    }

    public double getValuation(double marketPrice) {
        return quantity * (marketPrice - avgBuyPrice);
    }

    public double getProfitPercent(double marketPrice) {
        return ((marketPrice - avgBuyPrice) / avgBuyPrice) * 100;
    }

    public double getPnL(double marketPrice) {
        return quantity * (marketPrice - avgBuyPrice);
    }
}

interface ValuationService {
    double getMarketPrice(String symbol) throws SymbolNotFoundException;
}

interface PriceAlertObserver {
    void onPriceChange(String symbol, double newPrice);
}

class SymbolNotFoundException extends Exception {
    public SymbolNotFoundException(String message) {
        super(message);
    }
}

class InvalidTradeException extends Exception {
    public InvalidTradeException(String message) {
        super(message);
    }
}

class PortfolioManager {
    private final Map<String, List<Trade>> tradeMap = new HashMap<>();
    private final ValuationService valuationService;
    private final List<PriceAlertObserver> observers = new ArrayList<>();

    public PortfolioManager(ValuationService valuationService) {
        this.valuationService = valuationService;
    }

    public void addObserver(PriceAlertObserver observer) {
        observers.add(observer);
    }

    private void notifyObservers(String symbol, double newPrice) {
        for (PriceAlertObserver observer : observers) {
            observer.onPriceChange(symbol, newPrice);
        }
    }

    
    private double convertToINR(double usdValue) {
        double USD_TO_INR = 83.25;
        return usdValue * USD_TO_INR;
    }

    public void addTrade(Trade trade) throws InvalidTradeException {
        if (trade.quantity <= 0 || trade.price <= 0) {
            throw new InvalidTradeException("Invalid trade values.");
        }
        tradeMap.computeIfAbsent(trade.symbol, k -> new ArrayList<>()).add(trade);
    }

    public List<Crypto> computeHoldings() throws SymbolNotFoundException {
        List<Crypto> holdings = new ArrayList<>();
        Map<String, Double> priceCache = new HashMap<>();

        for (String symbol : tradeMap.keySet()) {
            List<Trade> trades = tradeMap.get(symbol);
            double totalQty = 0, totalCost = 0;

            for (Trade t : trades) {
                totalQty += t.quantity;
                totalCost += t.quantity * t.price;
            }

            if (totalQty == 0) continue;

            double avgPrice = totalCost / totalQty;

            double marketPriceUSD = valuationService.getMarketPrice(symbol);
            double marketPriceINR = convertToINR(marketPriceUSD);

            holdings.add(new Crypto(symbol, totalQty, avgPrice));
            priceCache.put(symbol, marketPriceINR);

            notifyObservers(symbol, marketPriceINR);
        }

        holdings.sort((a, b) -> Double.compare(
            b.getValuation(priceCache.get(b.symbol)),
            a.getValuation(priceCache.get(a.symbol))
        ));

        return holdings;
    }

    public void exportReport(String filename) {
        try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
            for (Crypto c : computeHoldings()) {
                double marketPriceUSD = valuationService.getMarketPrice(c.symbol);
                double marketPriceINR = convertToINR(marketPriceUSD);

                writer.printf(
                    "%s, Qty: %.2f, Value: $%.2f | ₹%.2f, P&L: $%.2f | ₹%.2f, Profit%%: %.2f%%%n",
                    c.symbol,
                    c.quantity,
                    c.getValuation(marketPriceUSD),
                    c.getValuation(marketPriceINR),
                    c.getPnL(marketPriceUSD),
                    c.getPnL(marketPriceINR),
                    c.getProfitPercent(marketPriceUSD)
                );
            }
        } catch (IOException | SymbolNotFoundException e) {
            System.err.println("Error while exporting report: " + e.getMessage());
        }
    }
}

public class CryptoPortfolioTracker {

    public static void main(String[] args) {
        System.out.println("=== Crypto Portfolio Tracker Started ===");

        Map<String, Double> prices = loadPrices("prices.csv");
        ValuationService valuationService = symbol -> {
            Double price = prices.get(symbol);
            if (price == null) throw new SymbolNotFoundException("Symbol not found: " + symbol);
            return price;
        };

        PortfolioManager manager = new PortfolioManager(valuationService);

        manager.addObserver((symbol, priceINR) -> {
            System.out.printf("Price update: %s → ₹%.2f%n", symbol, priceINR);
        });

        try (BufferedReader reader = new BufferedReader(new FileReader("trades.csv"))) {
            System.out.println(" Loading trades from trades.csv...");
            int tradeCount = 0;
            String line;

            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(",");
                if (parts.length == 3) {
                    try {
                        String symbol = parts[0].trim();
                        double quantity = Double.parseDouble(parts[1].trim());
                        double price = Double.parseDouble(parts[2].trim());
                        manager.addTrade(new Trade(symbol, quantity, price));
                        System.out.printf(" %s: %.4f @ $%.2f%n", symbol, quantity, price);
                        tradeCount++;
                    } catch (NumberFormatException | InvalidTradeException e) {
                        System.err.println(" Skipping invalid line: " + line);
                    }
                }
            }

            System.out.printf("Loaded %d trades successfully%n", tradeCount);

            manager.exportReport("pnl_report.csv");

            List<Crypto> holdings = manager.computeHoldings();
            double totalValueUSD = 0;
            double totalValueINR = 0;

            for (Crypto c : holdings) {
                double marketPriceUSD = valuationService.getMarketPrice(c.symbol);
                double marketPriceINR = marketPriceUSD * 83.25;

                totalValueUSD += c.getValuation(marketPriceUSD);
                totalValueINR += c.getValuation(marketPriceINR);
            }

            System.out.printf(
                " Portfolio Summary: %d holdings, Total Value: $%.2f | ₹%.2f%n",
                holdings.size(), totalValueUSD, totalValueINR
            );

            System.out.println(" Report generated: pnl_report.csv");

        } catch (Exception e) {
            System.err.println(" Error: " + e.getMessage());
        }
    }

    private static Map<String, Double> loadPrices(String filename) {
        Map<String, Double> prices = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new FileReader("prices.csv"))) {
            System.out.println(" Loading prices from prices.csv...");
            int priceCount = 0;
            String line;

            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(",");
                if (parts.length == 2) {
                    try {
                        String symbol = parts[0].trim();
                        double price = Double.parseDouble(parts[1].trim());
                        prices.put(symbol, price);

                        System.out.printf("  %s: $%.2f%n", symbol, price);
                        priceCount++;

                    } catch (NumberFormatException e) {
                        System.err.println(" Invalid price format: " + line);
                    }
                }
            }

            System.out.printf(" Loaded %d price quotes%n", priceCount);
        } catch (IOException e) {
            System.err.println(" Failed to load prices: " + e.getMessage());
        }
        return prices;
    }
}