/* groovylint-disable DuplicateListLiteral, DuplicateStringLiteral, UnnecessaryGetter */

/*
 * Timeouts
 */
@groovy.transform.Field
Integer one_hour_timeout = 60

/*
 * Properties
 */
@groovy.transform.Field
String metrics_node = 'dpvx024x'

@groovy.transform.Field
Map build_node_map =
[
    'otp-1.13.y':                       'daily_build && dsu12 && mdm9x15',
    'otp-1.30.2.y':                     'daily_build && dsu16 && mdm9x15',
    'otp-1.y':                          'daily_build && dsu16 && mdm9x15',
    'otp-framework-2.y':                'daily_build && dsu16 && mdm9x28',
    'otp-host-1.y':                     'daily_build && dsu16 && host',
    'otp-host-3.y':                     'daily_build && dsu16 && host',
    'otp-host-aivc-1.y':                'daily_build && dsu16 && host',
    'otp-imx8-3.y':                     'daily_build && dsu16 && imx8',
    'otp-imx8-sa515m-3.y':              'daily_build && dsu16 && imx8',
    'otp-ipth-1.y':                     'daily_build && dsu12 && mdm9x15',
    'otp-mdm9x28-2.y':                  'daily_build && dsu16 && mdm9x28',
    'otp-mdm9x28-2.50.2.y':             'daily_build && dsu16 && mdm9x28',
    'otp-mdm9x28-2.64.1.y':             'daily_build && dsu16 && mdm9x28',
    'otp-mdm9x28-2.69.0.y':             'daily_build && dsu16 && mdm9x28',
    'otp-mdm9x28-aivc-2.y':             'daily_build && dsu16 && mdm9x28',
    'otp-mdm9x50-2.y':                  'daily_build && dsu16 && mdm9x50',
    'otp-mdm9x50-sop1-2.y':             'daily_build && dsu16 && mdm9x50',
    'otp-mdm9x50-sop-2.y':              'daily_build && dsu16 && mdm9x50',
    'otp-oss-2.y':                      'daily_build && dsu16 && mdm9x15',
    'otp-oss-extap-3.y':                'daily_build && dsu16 && imx8',
    'otp-oss-imx8-3.y':                 'daily_build && dsu16 && imx8',
    'otp-oss-mdm9x28-2.y':              'daily_build && dsu16 && mdm9x28',
    'otp-oss-mdm9x50-2.y':              'daily_build && dsu16 && mdm9x50',
    'otp-oss-modemap-3.y':              'daily_build && dsu16 && sa415m',
    'otp-oss-sa415m-3.y':               'daily_build && dsu16 && sa415m',
    'otp-oss-sa515m-3.y':               'daily_build && dsu16 && sa515m',
    'otp-oss-modemap-sa515m-3.y':       'daily_build && dsu16 && sa515m',
    'otp-oss-modemap-sa515m-thick-3.y': 'daily_build && dsu16 && sa515m',
    'otp-oss-sa515m-thick-3.y':         'daily_build && dsu16 && sa515m',
    'otp-sa415m-3.y':                   'daily_build && dsu16 && sa415m',
    'otp-sa515m-3.y':                   'daily_build && dsu16 && sa515m',
    'otp-sa515m-thick-3.y':             'daily_build && dsu16 && sa515m',
    'otp-sa515m-le-2-1-3.y':            'daily_build && dsu16 && sa515m',
    // Variants
    'otp-imx8-mek-3.y':                 'daily_build && dsu16 && imx8',
    'otp-imx8-colibri-3.y':             'daily_build && dsu16 && imx8',
    'otp-imx8-phantom-gm-3.y':          'daily_build && dsu16 && imx8',
    'otp-imx8-mek-sa515m-3.y':          'daily_build && dsu16 && imx8',
    'otp-imx8-colibri-sa515m-3.y':      'daily_build && dsu16 && imx8',
    'otp-imx8-phantom-gm-sa515m-3.y':   'daily_build && dsu16 && imx8',
    // Feature branch
    'otp-imx8-5.4.24-2.1.0-3.y':        'daily_build && dsu16 && imx8',
    'otp-imx8-xl-gm-5.4.24-2.1.0-3.y':  'daily_build && dsu16 && imx8',
    'otp-imx8-5.4.3-2.0.0-3.y':         'daily_build && dsu16 && imx8',
    'otp-imx8-5.4.24-r00080.1-3.y':     'daily_build && dsu16 && imx8',
    'otp-mdm9x28-envision-2.y':         'daily_build && dsu16 && mdm9x28 && envision',
    'otp-mdm9x50-r15111.1-2.y':         'daily_build && dsu16 && mdm9x50',
    'otp-imx8-sa515m-r00075.1-3.y':     'daily_build && dsu16 && imx8 && basecode',
    'otp-sa515m-le-2-1-r00025.1-3.y':   'daily_build && dsu16 && sa515m && basecode',
    'otp-imx8-sa515m-r00060.1-3.2.1.y': 'daily_build && dsu16 && imx8',
    // Toolchain
    'otp-toolchain-imx8-3.y':           'daily_build && dsu16 && imx8',
    'otp-toolchain-mdm9x28-1.1.2.2.y':  'daily_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x28-1.y':        'daily_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x28-aivc-1.y':   'daily_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x28-pie-1.y':    'daily_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x40-1.y':        'daily_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x50-1.y':        'daily_build && dsu16 && mdm9x50',
    'otp-toolchain-mdm9x50-pie-1.y':    'daily_build && dsu16 && mdm9x50',
    'otp-toolchain-sa415m-3.y':         'daily_build && dsu16 && sa415m',
    'otp-toolchain-sa515m-3.y':         'daily_build && dsu16 && sa515m',
]

/* Defines and enables domains associated to a release to create context for their executions */
@groovy.transform.Field
Map test_domain_map = [
    'otp-1.30.2.y':                    ['APP', 'NAD', 'NADIF'],
    'otp-1.y':                         ['APP', 'NAD', 'NADIF'],
    'otp-ipth-1.y':                    ['APP', 'NAD', 'NADIF'],
    'ford-na-3.y':                     ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x28-2.y':                 ['APP', 'NAD', 'NADIF'] + ['HAL'],
    'otp-mdm9x28-aivc-2.y':            ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x28-2.50.2.y':            ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x28-2.64.1.y':            ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x28-2.69.0.y':            ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x50-2.y':                 ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x50-sop1-2.y':            ['APP', 'NAD', 'NADIF'],
    'otp-mdm9x50-sop-2.y':             ['APP', 'NAD', 'NADIF'],
    'otp-sa415m-3.y':                  ['APP', 'NAD'],
    'otp-sa415m-3.1.5.y':              ['APP', 'NAD'],
    'otp-sa515m-thick-3.y':            ['APP', 'NAD'],
    'otp-sa515m-le-2-1-3.y':           ['APP', 'NAD'],
    'otp-imx8-3.y':                    ['APP'],
    'otp-framework-2.y':               ['APP'],
    // CTP branch
    'ford-tcu-2.y':                    ['APP'],
    'didi-chj-1.y':                    ['APP'],
    'drt-entry-2.y':                   ['APP'],
    // Feature branch
    'otp-mdm9x50-r15111.1-2.y':        ['APP', 'NAD', 'NADIF'],
    // Tvip
    'Tvip':                            ['TVIP'],
]

/* Defines and enables domains associated to a release to create context for the otp ci build */
@groovy.transform.Field
Map ci_build_node_map =
[
    'otp-1.13.y':                      'ci_build && dsu12 && mdm9x15',
    'otp-1.30.2.y':                    'ci_build && dsu16 && mdm9x15',
    'otp-1.y':                         'ci_build && dsu16 && mdm9x15',
    'otp-framework-2.y':               'ci_build && dsu16 && mdm9x28',
    'otp-host-1.y':                    'ci_build && dsu16 && host',
    'otp-host-3.y':                    'ci_build && dsu16 && host',
    'otp-imx8-3.y':                    'ci_build && dsu16 && imx8',
    'otp-imx8-sa515m-3.y':             'ci_build && dsu16 && imx8',
    'otp-ipth-1.y':                    'ci_build && dsu12 && mdm9x15',
    'otp-mdm9x28-2.y':                 'ci_build && dsu16 && mdm9x28',
    'otp-mdm9x28-aivc-2.y':            'ci_build && dsu16 && mdm9x28 && aivc',
    'otp-mdm9x28-2.50.2.y':            'ci_build && dsu16 && mdm9x28 && aivc',
    'otp-mdm9x28-2.64.1.y':            'ci_build && dsu16 && mdm9x28',
    'otp-mdm9x28-2.69.0.y':            'ci_build && dsu16 && mdm9x28',
    'otp-mdm9x50-2.y':                 'ci_build && dsu16 && mdm9x50',
    'otp-mdm9x50-sop1-2.y':            'ci_build && dsu16 && mdm9x50',
    'otp-mdm9x50-sop-2.y':             'ci_build && dsu16 && mdm9x50',
    'otp-sa415m-3.y':                  'ci_build && dsu16 && sa415m',
    'otp-sa515m-3.y':                  'ci_build && dsu16 && sa515m',
    'otp-sa515m-thick-3.y':            'ci_build && dsu16 && sa515m',
    'otp-sa515m-le-2-1-3.y':           'ci_build && dsu16 && sa515m',
    // Feature branch
    'otp-mdm9x28-r00159.1-2.y':        'ci_build && dsu16 && mdm9x28',
    'otp-mdm9x28-r00005.1-2.50.2.y':   'ci_build && dsu16 && mdm9x28 && aivc',
    'otp-mdm9x50-r00160.1-2.y':        'ci_build && dsu16 && mdm9x50',
    'otp-mdm9x50-r15111.1-2.y':        'ci_build && dsu16 && mdm9x50',
    'otp-imx8-5.4.24-2.1.0-3.y':       'ci_build && dsu16 && imx8 && bsp5.4',
    'otp-imx8-5.4.3-2.0.0-3.y':        'ci_build && dsu16 && imx8 && bsp5.4',
    'otp-imx8-5.4.24-r00080.1-3.y':    'ci_build && dsu16 && imx8 && bsp5.4',
    'otp-imx8-sa515m-r00075.1-3.y':    'ci_build && dsu16 && imx8 && basecode',
    'otp-sa515m-le-2-1-r00025.1-3.y':  'ci_build && dsu16 && sa515m && basecode',
    // Toolchain
    'otp-toolchain-imx8-3.y':          'ci_build && dsu16 && imx8',
    'otp-toolchain-mdm9x28-1.y':       'ci_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x28-1.1.2.2.y': 'ci_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x28-aivc-1.y':  'ci_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x28-pie-1.y':   'ci_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x40-1.y':       'ci_build && dsu16 && mdm9x28',
    'otp-toolchain-mdm9x50-1.y':       'ci_build && dsu16 && mdm9x50',
    'otp-toolchain-mdm9x50-pie-1.y':   'ci_build && dsu16 && mdm9x28',
    'otp-toolchain-sa415m-3.y':        'ci_build && dsu16 && sa415m',
    'otp-toolchain-sa515m-3.y':        'ci_build && dsu16 && sa515m',
]

// In order to save space we're deleting non-daily builds
@groovy.transform.Field
List mainlineish_list = [
    'otp-host-3.y',
    'otp-imx8-3.y',
    'otp-imx8-sa515m-3.y',
    'otp-mdm9x28-2.y',
    'otp-mdm9x50-2.y',
    'otp-mdm9x50-sop1-2.y',
    'otp-mdm9x50-sop-2.y',
    'otp-sa415m-3.y',
    'otp-sa515m-3.y',
    'otp-sa515m-thick-3.y',
    'otp-sa515m-le-2-1-3.y',
]

/* If included the stages for CI testing will be executed */
@groovy.transform.Field
List allowed_ci_testing = [
    /* EDISON */        'otp-1.y', 'otp-1.30.2.y', 'otp-ipth-1.y',
    /* BELL */          'otp-mdm9x28-2.y', 'otp-mdm9x28-aivc-2.y',
    /* BELL */          'otp-mdm9x28-2.50.2.y', 'otp-mdm9x28-2.64.1.y', 'otp-mdm9x28-2.69.0.y',
    /* WATSON */        'otp-mdm9x50-2.y', 'otp-mdm9x50-sop1-2.y', 'otp-mdm9x50-sop-2.y',
    /* FERMI */         'otp-imx8-3.y', 'otp-sa415m-3.y',
    /* INTEGRATION */   'otp-mdm9x28-r00159.1-2.y', 'otp-mdm9x28-r00005.1-2.50.2.y',
    /* INTEGRATION */   'otp-mdm9x50-r00160.1-2.y', 'otp-mdm9x50-r15111.1-2.y',
]

/* Git - pipeline-cm
 *  Used to call the utManager
 */
@groovy.transform.Field
String pipeline_branch = 'master'

@groovy.transform.Field
String pipeline_remote = 'buic-scm:jenkins/pipeline-cm'

/*
 * Jenkins home basename log path for retrieving the parsed_log entries
 */
@groovy.transform.Field
String jenkins_base_log_path = '/opt/jenkins/homes/qh00420vmx'

/*
 * SDK
 */
@groovy.transform.Field
String constructor_jobname = 'SDK-CONSTRUCTOR'

@groovy.transform.Field
Map sdk_constructors_map = [
    'otp-mdm9x28-2.y': 'otp-mdm9x28-sdk-constructor-2.y',
    'otp-imx8-3.y'   : 'otp-imx8-sdk-constructor-3.y',
    'otp-sa415m-3.y' : 'otp-sa415m-sdk-constructor-3.y',
    'otp-sa515m-3.y' : 'otp-sa515m-sdk-constructor-3.y',
    'otp-sa515m-thick-3.y' : 'otp-sa515m-thick-sdk-constructor-3.y',
]

/*
 *  Functions
 */
String get_workspace() {
    if (isUnix()) { sh 'pwd > workspace' } else { bat 'echo %cd% > workspace' }
    workspace = readFile('workspace')
    workspace = workspace.trim() // Remove endline which causes joins to fail

    log.info "Using workspace as ${workspace}"

    return workspace
} /* get_workspace */

void check_dry_run(String language, String filesChangedText, String initialReport='') {
    if (!isUnix()) {
        error 'OS not supported'
    }

    dryCommandMap = [
        'shell': 'bash -n',
        'python': 'pylint -E',
    ]

    try {
        if (dryCommandMap.containsKey(language)) {
            sh("""for f in ${filesChangedText}; do [[ -r "\${f}" ]] && ${dryCommandMap[language]} "\${f}"; done""")
        } else if (language == 'groovy') {
            /* The environment need to be calculated
             * note that $ are escaped so they can be expanded in the linux env
             * it's important to negate the grep logig at the beginning with a '!'
             */
            sh("""
                ISSUER=\${JENKINS_URL}/crumbIssuer/api/xml
                VALIDATE=\${JENKINS_URL}/pipeline-model-converter/validate

                CRUMB=\$(curl -sk "\${ISSUER}?xpath=concat(//crumbRequestField,\\":\\",//crumb)")

                for f in ${filesChangedText}; do
                    if [[ -r "\${f}" ]]; then
                        { ! curl -ks -X POST -H \${CRUMB} -F "jenkinsfile=<\${f}" \${VALIDATE} |
                            grep -E '^(Errors encountered|WorkflowScript)';} || exit 1
                    fi
                done""")
        }
    } catch (hudson.AbortException e) {
        if (initialReport) {
            sh("seq 0 \$(wc -l < ${initialReport}) > report.txt")
        } else {
            sh("echo 'Your code has been rated at 0.0/10' > score")
        }
    } /* catch */
} /* check_dry_run */
