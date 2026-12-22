"""Generate a small, valid GGUF for native lifecycle tests only."""
import sys
import numpy as np
import gguf

out = gguf.GGUFWriter(sys.argv[1], "llama")
out.add_name("JNI lifecycle fixture")
out.add_context_length(512)
out.add_embedding_length(64)
out.add_block_count(1)
out.add_feed_forward_length(128)
out.add_head_count(2)
out.add_head_count_kv(2)
out.add_rope_dimension_count(32)
out.add_layer_norm_rms_eps(1e-5)
out.add_tokenizer_model("llama")
tokens = ["<unk>", "<s>", "</s>"] + [f"<0x{i:02X}>" for i in range(256)] + ["▁", "a"]
force_eos = "--eos" in sys.argv
if force_eos:
    tokens[0], tokens[2] = tokens[2], tokens[0]
out.add_token_list(tokens)
out.add_token_types(([3, 3, 2] if force_eos else [2, 3, 3]) + [6]*256 + [1, 1])
out.add_token_scores([0.0]*len(tokens))
out.add_bos_token_id(1)
out.add_eos_token_id(0 if force_eos else 2)
out.add_unk_token_id(2 if force_eos else 0)
rng = np.random.default_rng(42)
def matrix(name, rows, cols):
    if force_eos and name == "output":
        out.add_tensor("output.weight", np.zeros((rows, cols), dtype=np.float32))
        return
    out.add_tensor(name + ".weight", rng.normal(0, .02, (rows, cols)).astype(np.float32))

for name in ("token_embd", "output"):
    matrix(name, len(tokens), 64)
for name in ("output_norm", "blk.0.attn_norm", "blk.0.ffn_norm"):
    out.add_tensor(name + ".weight", np.ones(64, dtype=np.float32))
for name in ("q", "k", "v", "output"):
    matrix("blk.0.attn_" + name, 64, 64)
for name in ("gate", "up"):
    matrix("blk.0.ffn_" + name, 128, 64)
matrix("blk.0.ffn_down", 64, 128)
out.write_header_to_file()
out.write_kv_data_to_file()
out.write_tensors_to_file()
out.close()
