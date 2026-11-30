package com.controlgastos.argon;

public class CategorySummary {
    public String category;
    public String type;
    public double totalAmount;
    public int count;

    public CategorySummary() {}

    public CategorySummary(String category, String type, double totalAmount, int count) {
        this.category = category;
        this.type = type;
        this.totalAmount = totalAmount;
        this.count = count;
    }
}

