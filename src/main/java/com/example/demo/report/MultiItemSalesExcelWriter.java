package com.example.demo.report;

import org.springframework.stereotype.Component;

import java.io.OutputStream;

@Component
public class MultiItemSalesExcelWriter extends BaseMultiItemExcelWriter {
    public static final String FIXED_SALES_LEDGER = "Broiler Birds & Feed Sale in Open Market";

    public StreamSession openStream(OutputStream out) {
        return openStream(out, new MultiItemHeader(
                "Multi_Item_Sales_Data",
                "Sales Ledger",
                FIXED_SALES_LEDGER,
                "Sales"
        ));
    }
}
