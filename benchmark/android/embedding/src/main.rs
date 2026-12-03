use serde::{Deserialize, Serialize};
use std::ffi::{c_char, c_void, CString};
use std::fs;
use std::time::Instant;
use tokenizers::{Tokenizer, TruncationParams};

extern "C" {
    fn encoder_open(path: *const c_char) -> *mut c_void;
    fn encoder_close(encoder: *mut c_void);
    fn encode(encoder: *mut c_void, ids: *const i64, mask: *const i64, types: *const i64,
              count: usize, output: *const c_char, mean: bool, pooled: *mut f32, dims: usize) -> i32;
}

struct Engine(*mut c_void);
impl Drop for Engine {
    fn drop(&mut self) { unsafe { encoder_close(self.0); } }
}

#[derive(Deserialize)]
struct Query { id: String, query: String }

#[derive(Deserialize)]
struct Spec {
    query_prefix: String, output: String, mean: bool, dims: usize,
    ids: Vec<String>, starts: Vec<usize>, queries: Vec<Query>,
}

#[derive(Serialize)]
struct Row<'a> { id: &'a str, ranked_card_ids: Vec<&'a str>, native_search_ms: f64 }

fn run() -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let setup = Instant::now();
    let spec: Spec = serde_json::from_slice(&fs::read("spec.json")?)?;
    if spec.dims == 0 || spec.ids.len() < 3 || spec.ids.len() != spec.starts.len()
        || spec.starts.first() != Some(&0) || spec.starts.windows(2).any(|a| a[0] >= a[1]) {
        return Err("invalid index layout".into());
    }
    let bytes = fs::read("index.f32")?;
    if bytes.len() % (spec.dims * 4) != 0 { return Err("incomplete vector".into()); }
    let index: Vec<f32> = bytes.chunks_exact(4)
        .map(|b| f32::from_le_bytes(b.try_into().unwrap())).collect();
    drop(bytes);
    let windows = index.len() / spec.dims;
    if windows <= *spec.starts.last().unwrap() { return Err("missing final card".into()); }
    let mut tokenizer = Tokenizer::from_file("tokenizer.json")?;
    tokenizer.with_padding(None);
    tokenizer.with_truncation(Some(TruncationParams { max_length: 512, ..Default::default() }))?;
    let model = CString::new("model.onnx")?;
    let engine = Engine(unsafe { encoder_open(model.as_ptr()) });
    if engine.0.is_null() { return Err("could not open ONNX model".into()); }
    let output = CString::new(spec.output.as_bytes())?;
    let setup_ms = setup.elapsed().as_secs_f64() * 1000.0;
    let mut rows = Vec::new();
    for query in &spec.queries {
        let start = Instant::now();
        let tokens = tokenizer.encode(format!("{}{}", spec.query_prefix, query.query), true)?;
        let ints = |xs: &[u32]| xs.iter().map(|&x| i64::from(x)).collect::<Vec<_>>();
        let ids = ints(tokens.get_ids());
        let mask = ints(tokens.get_attention_mask());
        let types = ints(tokens.get_type_ids());
        let mut q = vec![0.0; spec.dims];
        let status = unsafe { encode(engine.0, ids.as_ptr(), mask.as_ptr(), types.as_ptr(),
                                     ids.len(), output.as_ptr(), spec.mean, q.as_mut_ptr(), q.len()) };
        if status != 0 { return Err("query encoding failed".into()); }
        let norm = q.iter().map(|x| x*x).sum::<f32>().sqrt();
        if !norm.is_finite() || norm <= 0.0 { return Err("invalid vector norm".into()); }
        for x in &mut q { *x /= norm; }
        let mut scores = Vec::with_capacity(spec.ids.len());
        for (card, &first) in spec.starts.iter().enumerate() {
            let end = spec.starts.get(card+1).copied().unwrap_or(windows);
            let best = index[first*spec.dims..end*spec.dims].chunks_exact(spec.dims)
                .map(|row| row.iter().zip(&q).map(|(a,b)| a*b).sum::<f32>()).fold(f32::NEG_INFINITY, f32::max);
            scores.push((best, &spec.ids[card]));
        }
        scores.sort_unstable_by(|a,b| b.0.total_cmp(&a.0).then_with(|| a.1.cmp(b.1)));
        let ranked_card_ids = scores.iter().take(3).map(|s| s.1.as_str()).collect();
        rows.push(Row {id: &query.id, ranked_card_ids, native_search_ms: start.elapsed().as_secs_f64()*1000.0});
    }
    let peak_rss = fs::read_to_string("/proc/self/status").ok().and_then(|text|
        text.lines().find_map(|line| line.strip_prefix("VmHWM:").and_then(|s| s.split_whitespace().next())
            .and_then(|s| s.parse::<u64>().ok()).map(|kb| kb*1024)));
    println!("{}", serde_json::json!({"predictions":rows,"setup_ms":setup_ms,"process_high_water_rss_bytes":peak_rss}));
    Ok(())
}
fn main() {
    if let Err(e) = run() { eprintln!("{e}"); std::process::exit(1); }
}
