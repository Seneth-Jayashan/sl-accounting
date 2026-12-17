import Quiz from "../models/Quiz.js";
import { parseDocxQuiz } from "../utils/docxQuizParser.js";


export const createQuiz = async (req, res) => {
    try {
        const { title, class: classField, duration, questions } = req.body;

        // Normalize class field to an array (support single id or array)
        const classes = Array.isArray(classField) ? classField : (classField ? [classField] : []);

        if (!title || classes.length === 0 || !duration) {
            return res.status(400).json({ success: false, message: "Missing required fields" });
        }

        // Ensure we save an array of class ids
        req.body.class = classes;
        const quiz = new Quiz(req.body);
        const savedQuiz = await quiz.save();

        res.status(201).json({ success: true, data: savedQuiz });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};


export const getAllQuizzes = async (req, res) => {
    try {
        const quizzes = await Quiz.find({ isDeleted: false })
            .populate("class", "name price coverImage description") 
            .sort({ createdAt: -1 });

        res.status(200).json({ success: true, count: quizzes.length, data: quizzes });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

export const getQuizById = async (req, res) => {
    try {
        const quiz = await Quiz.findOne({ _id: req.params.id, isDeleted: false })
            .populate("class", "name price coverImage description");

        if (!quiz) {
            return res.status(404).json({ success: false, message: "Quiz not found" });
        }

        const isStaff = req.user && (req.user.role === "admin" || req.user.role === "teacher");
        if (!isStaff) {
            const quizObj = quiz.toObject();
            if (Array.isArray(quizObj.questions)) {
                quizObj.questions = quizObj.questions.map((q) => ({
                    ...q,
                    explanation: undefined,
                    options: Array.isArray(q.options)
                        ? q.options.map(({ isCorrect, ...opt }) => opt)
                        : q.options,
                }));
            }
            return res.status(200).json({ success: true, data: quizObj });
        }

        res.status(200).json({ success: true, data: quiz });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

export const updateQuiz = async (req, res) => {
    try {
        const quiz = await Quiz.findById(req.params.id);

        if (!quiz) {
            return res.status(404).json({ success: false, message: "Quiz not found" });
        }

        const allowedFields = [
            "title",
            "description",
            "class",
            "questions",
            "duration",
            "passingPercentage",
            "isPublic",
            "isPublished",
            "isActive",
            "settings",
            "dueDate",
        ];
        for (const key of allowedFields) {
            if (req.body[key] !== undefined) {
                quiz[key] = req.body[key];
            }
        }
        
        const updatedQuiz = await quiz.save();

        res.status(200).json({ success: true, data: updatedQuiz });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

export const deleteQuiz = async (req, res) => {
    try {
        const quiz = await Quiz.findByIdAndUpdate(
            req.params.id,
            { isDeleted: true, isActive: false, deletedDate: new Date() },
            { new: true }
        );

        if (!quiz) {
            return res.status(404).json({ success: false, message: "Quiz not found" });
        }

        res.status(200).json({ success: true, message: "Quiz deleted successfully" });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

/**
 * @desc    Toggle Publish Status (Make visible to students)
 * @route   PATCH /api/quizzes/:id/publish
 */
export const togglePublish = async (req, res) => {
    try {
        const quiz = await Quiz.findById(req.params.id);
        if (!quiz) return res.status(404).json({ message: "Quiz not found" });

        quiz.isPublished = !quiz.isPublished;
        await quiz.save();

        res.status(200).json({ 
            success: true, 
            message: `Quiz ${quiz.isPublished ? 'Published' : 'Unpublished'}`,
            isPublished: quiz.isPublished 
        });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

/**
 * @desc    Toggle Active Status (Enable/Disable Quiz)
 * @route   PATCH /api/quizzes/:id/active
 */
export const toggleActive = async (req, res) => {
    try {
        const quiz = await Quiz.findById(req.params.id);
        if (!quiz) return res.status(404).json({ message: "Quiz not found" });

        quiz.isActive = !quiz.isActive;
        await quiz.save();

        res.status(200).json({ 
            success: true, 
            isActive: quiz.isActive 
        });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

/**
 * @desc    Get Quizzes by Class (For Student Course View)
 * @route   GET /api/quizzes/class/:classId
 */
export const getQuizzesByClass = async (req, res) => {
    try {
        const quizzes = await Quiz.find({ 
            class: req.params.classId, 
            isDeleted: false, 
            isPublished: true 
        }).select("title description duration quizType scheduledAt expiresAt");

        res.status(200).json({ success: true, data: quizzes });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

export const importQuizFromWord = async (req, res) => {
    try {
        if (!req.file) {
            return res.status(400).json({ success: false, message: "Please upload a .docx Word file." });
        }

        const questions = parseDocxQuiz(req.file.buffer);
        if (!questions || questions.length === 0) {
            return res.status(400).json({
                success: false,
                message: "No valid questions found in the Word file. Use numbered questions and options (1. 2. 3. 4.) with 'Answer: 1'."
            });
        }

        const rawTitle = req.body?.title?.trim() || req.file.originalname.replace(/\.docx$/i, "");
        let classIds = [];
        if (req.body?.class) {
            try {
                classIds = typeof req.body.class === "string" ? JSON.parse(req.body.class) : req.body.class;
            } catch {
                classIds = Array.isArray(req.body.class) ? req.body.class : [req.body.class];
            }
        }

        const newQuiz = new Quiz({
            title: rawTitle,
            description: req.body?.description || "Imported from Word document",
            class: Array.isArray(classIds) ? classIds : [],
            questions,
            quizType: req.body?.quizType || "live",
            duration: Number(req.body?.duration) || 30,
            isPublished: false, // Always saved as draft
            isPublic: req.body?.isPublic === "true" || req.body?.isPublic === true,
        });

        const savedQuiz = await newQuiz.save();
        res.status(201).json({ success: true, data: savedQuiz });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

export const getPublicQuizzes = async (req, res) => {
    try {
        const quizzes = await Quiz.find({
            isPublic: true,
            isPublished: true,
            isActive: true,
            isDeleted: false
        })
            .select("-questions.options.isCorrect -questions.explanation")
            .populate("class", "name")
            .sort({ createdAt: -1 });

        res.status(200).json({ success: true, data: quizzes });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};

export const importQuizFromWord = async (req, res) => {
    try {
        if (!req.file) {
            return res.status(400).json({ success: false, message: "Please upload a .docx Word file." });
        }

        const questions = parseDocxQuiz(req.file.buffer);
        if (!questions || questions.length === 0) {
            return res.status(400).json({
                success: false,
                message: "No valid questions found in the Word file. Use numbered questions and options (1. 2. 3. 4.) with 'Answer: 1'."
            });
        }

        const rawTitle = req.body?.title?.trim() || req.file.originalname.replace(/\.docx$/i, "");
        let classIds = [];
        if (req.body?.class) {
            try {
                classIds = typeof req.body.class === "string" ? JSON.parse(req.body.class) : req.body.class;
            } catch {
                classIds = Array.isArray(req.body.class) ? req.body.class : [req.body.class];
            }
        }

        const newQuiz = new Quiz({
            title: rawTitle,
            description: req.body?.description || "Imported from Word document",
            class: Array.isArray(classIds) ? classIds : [],
            questions,
            quizType: req.body?.quizType || "live",
            duration: Number(req.body?.duration) || 30,
            isPublished: false, // Always saved as draft
            isPublic: req.body?.isPublic === "true" || req.body?.isPublic === true,
        });

        const savedQuiz = await newQuiz.save();
        res.status(201).json({ success: true, data: savedQuiz });
    } catch (error) {
        res.status(500).json({ success: false, message: error.message });
    }
};