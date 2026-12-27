package com.example.demo.report;

import org.springframework.stereotype.Component;

import java.io.OutputStream;

@Component
public class MultiItemPurchaseExcelWriter extends BaseMultiItemExcelWriter {
    public static final String FIXED_PURCHASE_LEDGER = "Broiler Birds Purchase";

    public StreamSession openStream(OutputStream out) {
        return openStream(out, new MultiItemHeader(
                "Multi_Item_Purchase_Data",
                "Purchase Ledger",
                FIXED_PURCHASE_LEDGER,
                "Purchase"
        ));
    }
}
