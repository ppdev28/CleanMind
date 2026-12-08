package com.example.cleannotes.data.pdf;

import android.graphics.Bitmap;

interface IPdfDocument {
    int getPageCount();
    Bitmap renderPage(int index, int preferredWidth);
    oneway void close();
}
