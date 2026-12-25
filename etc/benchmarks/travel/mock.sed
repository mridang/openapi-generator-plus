# The Travel spec gives two ids a 7-character first group (4f4e4e1-, 3f3e3e1-), which is not a
# UUID; the SDKs reject it, correctly. The mock serves the same examples with the ids padded to 8.
s/4f4e4e1-/4f4e4e10-/g
s/3f3e3e1-/3f3e3e10-/g
