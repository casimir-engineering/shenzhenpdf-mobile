// The panel imports Tauri's dialog plugin only inside Tauri, which ShenzhenPDF is not: this stands in for it in the build.
export const open = async (): Promise<null> => null;
