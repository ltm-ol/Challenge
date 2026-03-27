package com.challenge;


import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public class EasyCodeVersion {

    private static final Map<String, Result> RESULT_MAP = new ConcurrentHashMap<>(1000);

    private static final List<Result> TOP_HIGH_CTR = new ArrayList<>(11);

    private static final List<Result> TOP_LOW_CPA = new ArrayList<>(11);

    public static void main(String[] args) {
        long start = System.currentTimeMillis();

        String inputPath = null;
        String outputFolder = null;

        for (int i = 0; i < args.length; i++) {
            if ("--input".equals(args[i]) && i + 1 < args.length) {
                inputPath = args[++i];
            } else if ("--output".equals(args[i]) && i + 1 < args.length) {
                outputFolder = args[++i];
            }
        }

        if (inputPath == null || inputPath.contains("\0")) {
            System.err.println("Invalid input file name: " + inputPath);
            return;
        }

        if (outputFolder == null || outputFolder.contains("\0")) {
            System.err.println("Invalid output directory name : " + outputFolder);
            return;
        }

        easyVersion(inputPath, outputFolder);

        System.out.printf("Process run in %d ms \n", System.currentTimeMillis() - start);
    }

    private static void easyVersion(String inputPath, String outputFolder) {
        try (
                BufferedReader bufferedReader = new BufferedReader(new FileReader(inputPath));
                Stream<String> lineStream = createParallelStream(bufferedReader);
        ) {
            bufferedReader.readLine();

            lineStream.forEach(line -> {
                if (line == null || line.isEmpty()) return;

                try {
                    String[] split = line.split(",");

                    String id = split[0];
                    int impressions = Integer.parseInt(split[2]);
                    int clicks = Integer.parseInt(split[3]);
                    int x100Spend = Math.round(Float.parseFloat(split[4]) * 100);
                    int conversions = Integer.parseInt(split[5]);

                    Result result = RESULT_MAP.computeIfAbsent(
                            id, idIn -> new Result()
                    );
                    result.totalImpressions.addAndGet(impressions);
                    result.totalClicks.addAndGet(clicks);
                    result.x100TotalSpend.addAndGet(x100Spend);
                    result.totalConversions.addAndGet(conversions);
                } catch (Exception e) {
                    System.out.printf("Error in line %s: %s\n", line, e.getMessage());
                }
            });

        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        processTop10(RESULT_MAP, outputFolder);
    }

    public static void processTop10(Map<String, Result> resultMap, String outputFolder) {
        Set<Map.Entry<String, Result>> results = resultMap.entrySet();

        for (Map.Entry<String, Result> resultEntry : results) {
            String key = resultEntry.getKey();
            Result result = resultEntry.getValue();

            if (key == null || result == null) continue;

            result.id = key;
            double currentCTR = result.getCtr();
            Double currentCpa = result.getCpa();

            if (TOP_HIGH_CTR.isEmpty()) {
                TOP_HIGH_CTR.add(result);
            } else {
                boolean insert = false;
                int size = TOP_HIGH_CTR.size();
                for (int i = 0; i < size; i++) {
                    Result currentTopResult = TOP_HIGH_CTR.get(i);
                    if (currentTopResult == null) break;

                    if (currentTopResult.getCtr() < currentCTR) {
                        TOP_HIGH_CTR.add(i, result);
                        if (TOP_HIGH_CTR.size() > 10) TOP_HIGH_CTR.remove(10);
                        insert = true;
                        break;
                    }
                }
                if (!insert && size < 10) TOP_HIGH_CTR.add(result);
            }

            if (currentCpa == null) continue;

            if (TOP_LOW_CPA.isEmpty()) {
                TOP_LOW_CPA.add(result);
            } else {
                boolean insert = false;
                int size = TOP_LOW_CPA.size();
                for (int i = 0; i < size; i++) {
                    Result currentTopResult = TOP_LOW_CPA.get(i);
                    if (currentTopResult == null) break;

                    if (currentTopResult.getCpa() > currentCpa) {
                        TOP_LOW_CPA.add(i, result);
                        if (TOP_LOW_CPA.size() > 10) TOP_LOW_CPA.remove(10);
                        insert = true;

                        break;
                    }
                }
                if (!insert && size < 10) TOP_LOW_CPA.add(result);
            }
        }

        Path path = new File(outputFolder).toPath();
        if (!Files.exists(path)) {
            try {
                Files.createDirectory(path);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        writeResults(new File(outputFolder, "top_high_ctr.csv"), TOP_HIGH_CTR);
        writeResults(new File(outputFolder, "top_low_cpa.csv"), TOP_LOW_CPA);
    }

    private static void writeResults(File outputFile, List<Result> results) {
        if (!outputFile.exists()) {
            try {
                outputFile.createNewFile();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        try (FileWriter writer = new FileWriter(outputFile, false)) {
            writer.write("campaign_id,total_impressions,total_clicks,total_spend,total_conversions,CTR,CPA\n");
            for (Result result : results) {
                writer.write(
                        String.format(Locale.US, "%s,%d,%d,%.2f,%d,%.8f,%s\n",
                                result.id, result.totalImpressions.get(),
                                result.totalClicks.get(), result.x100TotalSpend.get() / 100.0,
                                result.totalConversions.get(), result.getCtr(),
                                result.getCpa() != null ? String.format(Locale.US, "%.8f", result.getCpa()) : "null"
                        )
                );
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Stream<String> createParallelStream(BufferedReader bufferedReader) {
        Iterator<String> it = new Iterator<>() {
            String nextLine = null;

            @Override
            public boolean hasNext() {
                if (nextLine != null) {
                    return true;
                } else {
                    try {
                        nextLine = bufferedReader.readLine();
                        return (nextLine != null);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            }

            @Override
            public String next() {
                if (nextLine != null || hasNext()) {
                    String line = nextLine;
                    nextLine = null;
                    return line;
                } else {
                    throw new NoSuchElementException();
                }
            }
        };
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(
                it, Spliterator.ORDERED | Spliterator.NONNULL), true);
    }
}
