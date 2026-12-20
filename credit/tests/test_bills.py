from khatacredit import bills, samples


def test_gstin_checksum_roundtrip():
    g = bills.make_gstin("29", "ABCDE1234F")
    assert len(g) == 15 and bills.gstin_valid(g)
    bad = g[:-1] + ("A" if g[-1] != "A" else "B")
    assert not bills.gstin_valid(bad)
    assert not bills.gstin_valid(None)


def test_text_bills_read():
    for t in samples.TEXT_BILLS:
        f = bills.extract_from_text(t["text"])
        assert f.total_amount and f.total_amount > 0
        assert f.invoice_date is not None
        assert bills.gstin_valid(f.supplier_gstin)
