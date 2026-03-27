package com.challenge;


import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class SaveResourceVersion {

    public static final int BATCH_BUFFER = 500_000;

    private static final Map<ByteArrayWrapper, Result> RESULT_MAP = new ConcurrentHashMap<>(1000);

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

        saveMemoryVersion(inputPath, outputFolder);

        System.out.printf("Process run in %d ms \n", System.currentTimeMillis() - start);
    }

    private static void saveMemoryVersion(String inputPath, String outputFolder) {
        byte[] batchBuffer = new byte[BATCH_BUFFER];
        ReadBytesContext readContext = new ReadBytesContext();
        byte[] buffer = new byte[20];
        readContext.src = batchBuffer;
        readContext.dst = buffer;
        int batchLength;

        try (FileInputStream inputStream = new FileInputStream(inputPath)) {

            int byteRead;
            while ((byteRead = inputStream.read()) != -1) {
                if (((char) byteRead) == '\n') break;
            }

            int impressions = 0, clicks = 0, x100Spend = 0, conversions = 0;
            Calculating calculating = Calculating.ID;
            ByteArrayWrapper bytesWrapper = new ByteArrayWrapper();

            outer:
            while (true) {

                batchLength = inputStream.read(batchBuffer, 0, BATCH_BUFFER);
                if (batchLength <= 0) break;

                readContext.srcOffset = 0;

                while (readContext.srcOffset < batchLength) {
                    switch (calculating) {
                        case ID: {
                            Utils.readLineUntil(readContext, ',');
                            if (readContext.foundLineBreak) continue;
                            if (!readContext.foundDelimiter) continue outer;
                            Arrays.fill(bytesWrapper.bytes, (byte) '\0');
                            System.arraycopy(buffer, 0, bytesWrapper.bytes, 0, readContext.dstOffset);
                            readContext.srcOffset++;
                            readContext.dstOffset = 0;
                        }
                        case BYPASS: {
                            calculating = Calculating.BYPASS;
                            Utils.bypassInLineUntil(readContext, ',');
                            if (readContext.foundLineBreak) {
                                calculating = Calculating.ID;
                                continue;
                            }
                            if (!readContext.foundDelimiter) continue outer;
                            readContext.srcOffset++;
                            readContext.dstOffset = 0;
                        }
                        case IMPRESSION: {
                            calculating = Calculating.IMPRESSION;
                            Utils.readLineUntil(readContext, ',');
                            if (readContext.foundLineBreak) {
                                calculating = Calculating.ID;
                                continue;
                            }
                            if (!readContext.foundDelimiter) continue outer;
                            buffer[readContext.dstOffset] = '\0';
                            readContext.srcOffset++;
                            readContext.dstOffset = 0;
                            impressions = Utils.convertToInt(buffer);
                            if (impressions == -1) {
                                calculating = Calculating.ID;
                                continue;
                            }
                        }
                        case CLICK: {
                            calculating = Calculating.CLICK;
                            Utils.readLineUntil(readContext, ',');
                            if (readContext.foundLineBreak) {
                                calculating = Calculating.ID;
                                continue;
                            }
                            if (!readContext.foundDelimiter) continue outer;
                            buffer[readContext.dstOffset] = '\0';
                            readContext.srcOffset++;
                            readContext.dstOffset = 0;
                            clicks = Utils.convertToInt(buffer);
                            if (clicks == -1) {
                                calculating = Calculating.ID;
                                continue;
                            }
                        }
                        case SPEND: {
                            calculating = Calculating.SPEND;
                            Utils.readLineUntil(readContext, ',');
                            if (readContext.foundLineBreak) {
                                calculating = Calculating.ID;
                                continue;
                            }
                            if (!readContext.foundDelimiter) continue outer;
                            buffer[readContext.dstOffset] = '\0';
                            readContext.srcOffset++;
                            readContext.dstOffset = 0;
                            x100Spend = Utils.convertToX100(buffer);
                            if (x100Spend == -1) {
                                calculating = Calculating.ID;
                                continue;
                            }
                        }
                        case CONVERSION: {
                            calculating = Calculating.CONVERSION;
                            Utils.readLineUntil(readContext, '\n');
                            if (!readContext.foundDelimiter) continue outer;
                            buffer[readContext.dstOffset] = '\0';
                            readContext.srcOffset++;
                            readContext.dstOffset = 0;
                            conversions = Utils.convertToInt(buffer);
                            calculating = Calculating.ID;
                            if (conversions == -1) {
                                continue;
                            }
                        }
                    }

                    Result result = RESULT_MAP.get(bytesWrapper);
                    if (result == null)
                        result = RESULT_MAP.computeIfAbsent(
                                ByteArrayWrapper.clone(bytesWrapper), byteArrayWrapper -> new Result()
                        );
                    result.totalImpressions.addAndGet(impressions);
                    result.totalClicks.addAndGet(clicks);
                    result.x100TotalSpend.addAndGet(x100Spend);
                    result.totalConversions.addAndGet(conversions);
                }
            }

        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        processTop10(outputFolder);
    }

    public static void processTop10(String outputFolder) {
        Set<Map.Entry<ByteArrayWrapper, Result>> results = RESULT_MAP.entrySet();

        for (Map.Entry<ByteArrayWrapper, Result> resultEntry : results) {
            ByteArrayWrapper keyBytes = resultEntry.getKey();
            Result result = resultEntry.getValue();

            if (keyBytes == null || result == null) continue;

            result.id = keyBytes.toString();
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
}
