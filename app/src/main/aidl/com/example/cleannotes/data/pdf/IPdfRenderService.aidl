package com.example.cleannotes.data.pdf;

import android.os.ParcelFileDescriptor;
import com.example.cleannotes.data.pdf.IPdfDocument;

interface IPdfRenderService {
    IPdfDocument open(in ParcelFileDescriptor file);
}
