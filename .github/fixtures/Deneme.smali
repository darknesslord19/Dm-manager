.class public Lcom/ornek/Deneme;
.super Ljava/lang/Object;
.source "Deneme.java"


# direct methods
.method public constructor <init>()V
    .registers 1

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method public static topla(I)I
    .registers 3

    if-lez p0, :cond_0

    const/4 v0, 0x1

    add-int v1, p0, v0

    return v1

    :cond_0
    const/4 v0, 0x0

    :goto_0
    add-int/lit8 v0, v0, 0x1

    const/16 v1, 0xa

    if-lt v0, v1, :goto_0

    return v0
.end method
