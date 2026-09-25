#!/usr/bin/env groovy
/* groovylint-disable DuplicateStringLiteral */
/*
This pipe wraps the testing triggers to coordinate the FORK-JOIN operation
to trigger the promote-to-stable mechanism at the end of all required testing.

Author: Angel Garcia
With some functions taken from HTP-APP-BUILD.groovy

*/

/* Global to all functions */
@groovy.transform.Field
List ctp_releases = ['ford-tcu-2.y', 'didi-chj-1.y', 'drt-entry-2.y']

// Only Conmod Lines
def all_releases = [
    'otp-sa515m-thick-3.y',
    'conmod-sa515m-3.y',
    'conmod-sa515m-cl46-3.y',
    'conmod-sa515m-cl46r3-3.y',
    'conmod-sa515m-cl8r1-3.y',
    'conmod-sa515m-cl8r12-3.y',
    /* Feature Line - QC CPLs */
    'conmod-sa515m-r18025.2-3.y',
    'conmod-sa515m-r18026.1-3.y'
]

Map test_domain_map = [
    'otp-sa515m-thick-3.y':            ['APP', 'NAD'],
    'conmod-sa515m-3.y':               ['APP', 'NAD'],
    'conmod-sa515m-cl46-3.y':          ['APP', 'NAD'],
    'conmod-sa515m-cl46r3-3.y':        ['APP', 'NAD'],
    'conmod-sa515m-cl8r1-3.y':         ['APP', 'NAD'],
    'conmod-sa515m-cl8r12-3.y':         ['APP', 'NAD'],
    /* Feature Line - QC CPLs */
    'conmod-sa515m-r18025.2-3.y':      ['APP', 'NAD'],
    'conmod-sa515m-r18026.1-3.y':      ['APP', 'NAD']
]
//

Map domain_test_map =
[
    'BELL': [
            //'APPFW':    ['conti-apm', 'conti-time-mgr', 'conti-swl', 'conti-debug-console'], // Removed temporally Covid-19
            //'INFRA':     ['conti-power-mgr', 'conti-ipc', 'conti-persistence', 'conti-tp-common'], // Removed temporally Covid-19
            //'MODEMAPP':  ['conti-psapcall'], // Removed temporally Covid-19
            //'MODEMLLEV': [],
            //'SECLO':     ['conti-location-mgr', 'conti-hal-plugins-qcom', 'conti-openssl-engine'], // Removed temporally Covid-19
            //'SOCLL':     ['conti-libcas-hal', 'conti-connection-mgr', 'audio-controller'], // Removed temporally Covid-19
            'WIFI':      ['conti-wifi'],],
    'TVIP': ['TVIP':     ['conti-tvip-vuc'],]
]

// Only releases marked in mainineish should trigger domain test
List mainlineish_list = ['otp-1.y','otp-mdm9x28-2.y','otp-mdm9x50-2.y', 'otp-mdm9x28-aivc-2.y', 'Tvip']

// Nodes
def platform = get_platform(params.RELEASE_ID)
String build_node = 'gerrit_review && redhat'
String monitor_node = 'zud6418u16a'
String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'conmod-cm'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Metrics
def stash_name = 'build-properties'

// Declare variables at global level
def checkout_to
def parsing_rule
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace
status_failure = 'FAILURE'

/* Dear integrator of the future: Since globals are shared across nodes,
*  be sure that stored objects in local variables implement the Serializable class.
*  Ex: String, Boolean
*/
def is_daily_build = (params.BASELINE_NAME =~ '_JENKINS_') ? true : false
def is_tvip_build = (params.BASELINE_NAME =~ '_rh850') ? true : false
def promote_script = (is_tvip_build) ? 'promote_to_stable_tvip.sh' : 'promote_to_stable.sh'

/*
*   stream_map:
*       splitted by nodes, probably one day everything will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/

def stream_map = [
    (build_node):
    [
        'Init'           : all_releases,
    ],
    (monitor_node):
    [
        'Triggers'       : ['otp-1.y',
                            'otp-ipth-1.y',
                            'otp-1.30.2.y',
                            'otp-framework-2.y',
                            'otp-mdm9x28-2.y',
                            'otp-mdm9x28-aivc-2.y',
                            'otp-mdm9x28-2.50.2.y',
                            'otp-mdm9x28-2.64.1.y',
                            'otp-mdm9x28-2.69.0.y',
                            'otp-mdm9x50-2.y',
                            'otp-mdm9x50-sop1-2.y',
                            'otp-mdm9x50-sop-2.y',
                            'otp-mdm9x28-r00168.1-2.y',
                            'otp-sa415m-3.y',
                            'otp-sa415m-3.1.5.y',
                            'otp-sa515m-thick-3.y',
                            'otp-sa515m-le-2-1-3.y',
                            // Conmod
                            'conmod-sa515m-3.y',
                            'conmod-sa515m-cl46-3.y',
                            'conmod-sa515m-cl46r3-3.y',
                            'conmod-sa515m-cl8r1-3.y',
                            'conmod-sa515m-cl8r12-3.y',
                            /* Feature Line - QC CPLs */
                            'conmod-sa515m-r18025.2-3.y',
                            'conmod-sa515m-r18026.1-3.y',
                            //
                            'otp-imx8-3.y',
                            // Feature branch
                            'otp-imx8-r00055.2-3.y',
                            'otp-mdm9x28-r00005.1-2.50.2.y',
                            'otp-mdm9x28-swl-feature-2.y',
                            'otp-mdm9x28-r16802.1-2.y',
                            'otp-mdm9x50-r00160.1-2.y',
                            'otp-mdm9x50-r15111.1-2.y',
                            'otp-mdm9x50-swl-feature-2.y',
                            'otp-sa415m-r00055.2-3.y',
                            'otp-sa515m-thick-r00075.1-3.y',
                            // CTP
                            'ford-tcu-2.y',
                            'didi-chj-1.y',
                            'drt-entry-2.y',
                            // Tvip
                            'Tvip'],
    ],
    /* Currently, Promote to Stable only applies for otp-mdm9x28-2.y */
    (metrics_node):
    [
        'Promote Stable Metrics' : [ 'otp-mdm9x28-2.y' ],
        'Promote Stable' :         [ 'otp-mdm9x28-2.y' ],
    ],
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BASELINE_NAME=${env.BASELINE_NAME}",
    "BUILD_LOG_URL=${env.BUILD_URL}",
    "BUILD_NUMBER=${env.BUILD_NUMBER}",
    "JENKINS_HOME=${env.JENKINS_HOME}",
    "JOB_BASE_NAME=${env.JOB_BASE_NAME}",
    "JOB_NAME=${env.JOB_NAME}",
/* From build parameters */
    "CAS_TARGET_HW=${params.CAS_TARGET_HW}",
    'PUSH_RESULTS=false',
    "RELEASE_ID=${params.RELEASE_ID}",
    "SEND_TO=${params.SEND_TO}",
]

/* prepare allowed stages */
build_stages = stream_map[build_node]
monitor_stages = stream_map[monitor_node]
metrics_stages = stream_map[metrics_node]

/* Global variables needed by parallel executions */
job_jenkins_path = [:]
executions = [:]

if (!test_domain_map.containsKey(params.RELEASE_ID)) {
    error "Build instructions have not been specified for: ${params.RELEASE_ID}"
}

/***********************************************/
stage_name = 'Init'
/***********************************************/
if (build_stages[stage_name].contains(params.RELEASE_ID)) {
    node(build_node)
    {
        workspace = util.get_workspace()
        checkout_to = "${workspace}/.launchers"
        parsing_rule = "${checkout_to}/config/parsing/subaru"

        try {
            timestamps
            {
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
                stage("${stage_name}")
                {
                    /* Prepare all related with parallel executions */
                    general_test = (params.BUILD_CONFIG != "rh850_f1k")? test_domain_map[RELEASE_ID].collect():[]
                    for (domain in general_test) {
                        executions["general-${domain}"] = create_execution(workspace, checkout_to, "general", domain, "", params.BASELINE_NAME)
                    }
                    println("Platform: " + platform)
                    if (mainlineish_list.contains(params.RELEASE_ID)) {
                        if (domain_test_map[platform]) {
                            domain_test = (params.BUILD_CONFIG != "rh850")? domain_test_map[platform].keySet():[:]
                            for (domain in domain_test) {
                                domain_str = domain_test_map[platform][domain].join(',')
                                executions["domain-${domain}"] = create_execution(workspace, checkout_to, "domain", domain, domain_str, params.BASELINE_NAME)
                            }
                        }
                    }
                } /* stage */
            } /* timestamp */
        } catch (err) {
            echo err.toString()
            currentBuild.result = status_failure
        } finally {
            withEnv(env_list)
            {
                currentBuild.description = "${env.BASELINE_NAME}"
                step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: false, useProjectRule: true])
            } /* withEnv */
            /* Free space from the node */
            deleteDir()
        } /* finally */
    } /* node */
} /* check stage */

/***********************************************/
stage_name = 'Triggers'
/***********************************************/
if (currentBuild.result != status_failure && monitor_stages[stage_name].contains(params.RELEASE_ID)) {
    try {
        timestamps
        {
            stage("${stage_name}")
            {
                parallel executions
            } /* stage */
        } /* timestamp */
    } catch (err) {
        echo err.toString()
        currentBuild.result = status_failure
    } /* catch */
} /* check stage */

if (currentBuild.result != status_failure) {
    node(metrics_node) {
        workspace = util.get_workspace()
        checkout_to = "${workspace}/.launchers"

        try {
            timestamps
            {
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
                /***********************************************/
                stage_name = 'Promote Stable Metrics'
                /***********************************************/
                if (metrics_stages[stage_name].contains(params.RELEASE_ID) && (is_daily_build)) {
                    stage("${stage_name}")
                    {
                        env_list.add("WORKSPACE=" + workspace)
                        withEnv(env_list)
                        {
                            /*To DO, by now there is only one tvip variant which is tested (rh850). When more variants are added, will be necessary to pass BUILD_CONFIG argument too*/
                            sh("python3 ${checkout_to}/jenkins_trigger_promote_to_stable.py ${env.RELEASE_ID} ${env.BASELINE_NAME}")
                            /* Notification of Summary*/
                            sh("python3 ${checkout_to}/promote_report_email_generator.py ${env.WORKSPACE} ${env.BUILD_NUMBER} ${env.SEND_TO}")
                            save_environment(workspace, properties_file, stash_name)
                            env_list = update_environment(stash_name, properties_file, env_list)
                        } /* withEnv */
                    } /* stage */
                } /* check stage */

                /***********************************************/
                stage_name = 'Promote Stable'
                /***********************************************/
                if(metrics_stages[stage_name].contains(params.RELEASE_ID) && (is_daily_build)) {
                    stage("${stage_name}")
                    {
                        env_list = update_environment(stash_name, properties_file, env_list)
                        withEnv(env_list)
                        {
                            if("${env.PUSH_RESULTS}" == 'true') {
                                sh("bash ${checkout_to}/linux/${promote_script} ${env.WORKSPACE} ${env.BASELINE_NAME}")
                                save_environment(workspace, properties_file, stash_name)
                                env_list = update_environment(stash_name, properties_file, env_list)
                            }
                        } /* withEnv */
                    } /* stage */
                } /* check stage */
            } /* timestamp */
        } catch (err) {
            echo err.toString()
            currentBuild.result = status_failure
        } finally {
            withEnv(env_list)
            {
                currentBuild.description = "${env.BASELINE_NAME}"
                step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: false, useProjectRule: true])
            } /* withEnv */
            /* Free space from the node */
            deleteDir()
        } /* finally */

    } /* node */
} /* check build result */
/* End Main Execution */

/*
 * Method definition
 */
def update_list(String element, List env_list) {
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    List env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list) {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key ) {
            found = true
            if(element_value != env_value) {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ) {
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name) {
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if(isUnix()){
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list) {
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    List env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list) {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties) {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value) {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties) {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list) {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key) {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists) {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */


def get_platform(String release_id) {
    /* This function validates the release id string and returns the related platform*/
    def matcher = release_id =~ /(mdm9x[2-9]\d|sa415m|sa515m|imx8|framework|host|Tvip|ipth|1\.30\.2|1\.y|ford|drt)/
    def platform = (matcher[0][1]=="framework")? 'mdm9x28':matcher[0][1] // This statement should be changed when framework is enabled to test WATSON as well

    switch (platform) {
        case 'mdm9x28': platform = 'BELL'; break;
        case 'mdm9x50': platform = 'WATSON'; break;
        case 'sa415m':  platform = 'FERMI_AP_4.5G'; break;
        case 'imx8':    platform = 'FERMI_AP_4.5G'; break;
        case 'sa515m':  platform = 'FERMI_5G'; break;
        case 'Tvip':    platform = 'TVIP'; break;
        default:        platform = platform.toUpperCase()
    }
    return platform
}

def create_execution(String workspace, String checkout_to, String type, String dist, String domains, String baseline_name) {
    /* Create a jenkins job execution for parallel testing
    type:     general | domain          -> Testing type
    dist:     APP | NAD | APPFW ...etc  -> Distinction string to insert in job name templates
    */
    def prefix
    def release_id = params.RELEASE_ID
    def build_config = params.BUILD_CONFIG ?: ''
    def job_base_name = ''
    def needs_wait = true
    List env_list = []

    /* Parameters passed to the downstream jobs */
    def job_parameter_list = [
            string(name: 'RELEASE_ID', value: params.RELEASE_ID),
            string(name: 'BASELINE_NAME', value: params.BASELINE_NAME),
            string(name: 'BUILD_FILES_URL', value: params.BUILD_FILES_URL),
            string(name: 'JobPriority', value: "1"),
        ]

    /* For now, only tvip consumes this token */
    if (build_config){job_parameter_list.add(string(name: 'BUILD_CONFIG', value: build_config))}
    /* For now, only cmw consumes this token */
    if (dist.contains('CMW'))
        job_parameter_list.add(string(name: 'RANDOMIZE', value: 'true'))
    /* For now, only otp-framework-2.y consumes this token */
    if ( params.RELEASE_ID == 'otp-framework-2.y') {
        job_parameter_list.add(string(name: 'CAS_TARGET_HW', value: params.CAS_TARGET_HW))
    }

    if (release_id in ctp_releases) {
        /* There are two kinds of CTP builds:
         *  If it the baseline ends with CTP the prefix changes
         */
        needs_wait = false
        if (baseline_name.endsWith('-ctp')) {
            prefix = 'CTP-'
        } else {
            prefix = 'PD-'
        }
    } else {
        prefix = 'HTP-'
    }

    release_id = release_id.toUpperCase()
    release_id = release_id.replaceFirst('OTP-', '')
    release_id = release_id.replace('.Y', 'Y') // replaceALL takes a regex as argument but using ~// is not allowed in the sandbox

    if (type == "domain") {
        job_base_name = prefix + dist + '-GERRIT-TEST'
        needs_wait = false
        job_parameter_list.add(string(name: 'DOMAIN_PACKAGE', value: domains))
    } else switch (release_id) {
        case ~/.*FRAMEWORK.*/:  hw =  params.CAS_TARGET_HW.toUpperCase()
                                job_base_name = prefix + dist +'-FRAMEWORK-2Y-'+ hw +'-TEST'; break;
        case ~/.*TVIP.*/:      job_base_name = 'TVIP-VUC-'+ build_config.toUpperCase() +'-TEST'; break;
        default:                job_base_name = prefix + dist +'-'+ release_id + '-TEST';
    }

    /* Get the full Jenkins job_name */
    String properties_file = "${job_base_name}.properties"
    sh("python3 ${checkout_to}/jenkins_job_finder.py ${job_base_name} true")
    stash includes: "${properties_file}", name: job_base_name //Use job_base_name as stash
    env_list = update_environment(job_base_name, properties_file, env_list)
    withEnv(env_list) {
        job_jenkins_path["${job_base_name}"] = env."${job_base_name}"
    }

    //.properties is only used here as bridge to save job_jenkins_path
    sh("[ -f ${properties_file} ] && rm ${properties_file}")

    def cmd = {
        println("Starting ${job_base_name} > ${job_parameter_list.toString()}")
        /* explicit 'wait: true' to wait until all launched Jobs finish
         * explicit 'propagate: false' to not mark parent as failed on child Jobs failure.
         */
        build(
            job: job_jenkins_path[job_base_name],
            wait: needs_wait, propagate: false,
            parameters: job_parameter_list,
        )
        println('Ending ' + job_base_name)
    }
    return cmd
}
